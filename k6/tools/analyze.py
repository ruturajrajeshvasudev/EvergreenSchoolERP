#!/usr/bin/env python3
"""Turns k6/results/raw/<label>.* into k6/results/data.json, which the report is made from.
For the load levels, only the time with all users logged in counts (vus at its maximum)."""
import csv, gzip, json, os, re, sys
from collections import defaultdict, Counter
RAW = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'results', 'raw')

def pct(v, p):
    if not v: return None
    v = sorted(v); i = (len(v) - 1) * p; lo = int(i); hi = min(lo + 1, len(v) - 1)
    return round(v[lo] + (v[hi] - v[lo]) * (i - lo), 1)

def stats(rows, seconds):
    d = [r[1] for r in rows]; bad = sum(1 for r in rows if r[2])
    return {'n': len(d), 'rps': round(len(d) / seconds, 2) if seconds else None, 'avg': round(sum(d) / len(d), 1) if d else None, 'p50': pct(d, .5), 'p95': pct(d, .95),
            'p99': pct(d, .99), 'max': pct(d, 1), 'err': round(100 * bad / len(d), 3) if d else None, 'errors': bad}

def read(label):
    reqs, vus, scen = [], [], defaultdict(list)
    status = Counter()
    with gzip.open(f'{RAW}/{label}.csv.gz', 'rt') as f:
        for r in csv.DictReader(f):
            m = r['metric_name']
            if m == 'http_req_duration':
                t = int(r['timestamp']); bad = r['expected_response'] == 'false'
                reqs.append((t, float(r['metric_value']), bad, r['name'], r['scenario'], r['status']))
            elif m == 'vus': vus.append((int(r['timestamp']), float(r['metric_value'])))
            elif m == 'dropped_iterations': status['dropped:' + r['scenario']] += float(r['metric_value'])
    return reqs, vus, status

def system(label):
    rows = list(csv.DictReader(open(f'{RAW}/{label}.sys.csv'))); out = []
    f = lambda r, k: float(r[k]) if r[k] not in ('', 'null', 'NaN', '-1') else 0.0
    for a, b in zip(rows, rows[1:]):
        dt = f(b, 'epoch') - f(a, 'epoch')
        if dt <= 0: continue
        cpu = lambda k: round(100 * max(0, f(b, k) - f(a, k)) / dt, 1)
        out.append({'t': f(b, 'epoch'), 'host': round(100 * f(b, 'host_cpu'), 1), 'java': cpu('java_cpu_s'), 'mysqld': cpu('mysqld_cpu_s'), 'k6': cpu('k6_cpu_s'),
            'heap': f(b, 'heap_mb'), 'committed': f(b, 'heap_committed_mb'), 'java_rss': round(f(b, 'java_rss_mb')), 'mysql_rss': round(f(b, 'mysqld_rss_mb')), 'k6_rss': round(f(b, 'k6_rss_mb')), 'threads': f(b, 'threads'),
            'gc_pct': round(100 * (f(b, 'gc_ms') - f(a, 'gc_ms')) / (dt * 1000), 2), 'gcs': f(b, 'gc_count') - f(a, 'gc_count'), 'busy': f(b, 'tomcat_busy'), 'tthreads': f(b, 'tomcat_threads'), 'conns': f(b, 'tomcat_conns'),
            'active': f(b, 'hik_active'), 'pending': f(b, 'hik_pending'), 'qps': round((f(b, 'questions') - f(a, 'questions')) / dt), 'running': f(b, 'threads_running'),
            'slow': f(b, 'slow_queries') - f(a, 'slow_queries'), 'lockw': f(b, 'innodb_row_lock_waits') - f(a, 'innodb_row_lock_waits'), 'diskreads': f(b, 'innodb_buffer_pool_reads') - f(a, 'innodb_buffer_pool_reads')})
    return out

def summary(rows):
    if not rows: return {}
    o = {}
    for k in ('host', 'java', 'mysqld', 'k6', 'heap', 'java_rss', 'mysql_rss', 'k6_rss', 'threads', 'gc_pct', 'busy', 'tthreads', 'conns', 'active', 'pending', 'qps', 'running'):
        v = [r[k] for r in rows]; o[k] = {'avg': round(sum(v) / len(v), 1), 'max': max(v)}
    for k in ('slow', 'lockw', 'gcs', 'diskreads'): o[k] = sum(r[k] for r in rows)
    return o

def series(reqs, t0, t1, w):
    b = defaultdict(list)
    for r in reqs: b[(r[0] - t0) // w].append(r)
    return [{'t': i * w, 'rps': round(len(b[i]) / w, 1), 'p50': pct([x[1] for x in b[i]], .5), 'p95': pct([x[1] for x in b[i]], .95), 'err': round(100 * sum(1 for x in b[i] if x[2]) / len(b[i]), 2) if b[i] else 0}
            for i in range(0, (t1 - t0) // w + 1)]

def sql(label):
    return list(csv.DictReader(open(f'{RAW}/{label}.sql.tsv'), delimiter='\t', quoting=csv.QUOTE_NONE))

def analyse(label):
    reqs, vus, extra = read(label); sysr = system(label); d = {'label': label}
    top = max(v for _, v in vus) if vus else 0
    t0, t1 = min(r[0] for r in reqs), max(r[0] for r in reqs); a, b = t0, t1
    if label.startswith(('u', 'soak', 'bulk')):
        hold = [t for t, v in vus if v >= top]; a, b = min(hold) + 2, max(hold)
    inw = [r for r in reqs if a <= r[0] <= b]; sec = b - a + 1
    d.update(users=top, start=t0, window=sec, all=stats(inw, sec), whole=stats(reqs, t1 - t0 + 1))
    by = defaultdict(list)
    for r in inw: by[r[3]].append(r)
    d['api'] = {k: stats(v, sec) for k, v in sorted(by.items())}
    lg = [r for r in reqs if r[3] == 'POST /api/auth/login']; d['login'] = stats(lg, t1 - t0 + 1) if lg else None
    if lg: d['login']['span'] = max(r[0] for r in lg) - min(r[0] for r in lg) + 1; d['login']['ok'] = sum(1 for r in lg if r[5] == '200'); d['login']['429'] = sum(1 for r in lg if r[5] == '429')
    d['status'] = dict(Counter(f'{r[5]}' for r in reqs)); d['bad'] = dict(Counter(f'{r[3]} {r[5]}' for r in reqs if r[2]).most_common(15)); d['extra'] = dict(extra)
    d['scen'] = {}
    for s in sorted({r[4] for r in reqs if r[4]}):
        x = [r for r in reqs if r[4] == s]; u, w = min(r[0] for r in x), max(r[0] for r in x)
        no_login = [r for r in x if '/api/auth/login' not in r[3]]
        d['scen'][s] = {**stats(x, w - u + 1), 'sys': summary([y for y in sysr if u + 2 <= y['t'] <= w]), 'other': stats(no_login, w - u + 1), 'dropped': extra.get('dropped:' + s, 0)}
    d['sys'] = summary([r for r in sysr if a <= r['t'] <= b]); w = 5 if t1 - t0 < 600 else 15
    d['series'] = series(reqs, t0, t1, w); d['sysseries'] = [{**r, 't': round(r['t'] - t0, 1)} for r in sysr if t0 - 4 <= r['t'] <= t1 + 4]
    d['sql'] = [{**{k: (v if k == 'DIGEST_TEXT' else float(v)) for k, v in r.items()}, 'DIGEST_TEXT': re.sub(r'\s+', ' ', r['DIGEST_TEXT'])[:1500]} for r in sql(label)[:15]]
    return d

if __name__ == '__main__':
    out = os.path.join(RAW, '..', 'data.json'); data = json.load(open(out)) if os.path.exists(out) else {}
    for l in sys.argv[1:]:
        data[l] = d = analyse(l); s = d['sys']; g = lambda k: f"{s[k]['avg']:.0f}/{s[k]['max']:.0f}"
        print(f"{l}: users {d['users']:.0f} rps {d['all']['rps']} p50 {d['all']['p50']} p95 {d['all']['p95']} p99 {d['all']['p99']} max {d['all']['max']} err% {d['all']['err']} | host {g('host')} java {g('java')} mysql {g('mysqld')} k6 {g('k6')} heap {g('heap')} busy {g('busy')} active {g('active')} pend {g('pending')} thr {g('threads')} slow {s['slow']:.0f} lockw {s['lockw']:.0f} | login {d['login'] and (d['login']['p95'], d['login']['max'])} bad {d['bad']}")
    json.dump(data, open(out, 'w'))
