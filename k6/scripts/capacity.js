// How many requests a second the backend can answer, whatever the number of people: RATES pages a second,
// STEP seconds each, by 1,000 people who are logged in already and do not pause. Start the test backend with
// a higher limit per user first (USER_LIMIT, see README), or the 100 calls a minute stop the test, not the server.
import http from 'k6/http';
import { common, person, setSession, onePage, BASE } from './lib.js';
import exec from 'k6/execution';
const rates = (__ENV.RATES || '100,200,400,600,800,1000').split(',').map(Number), step = Number(__ENV.STEP || 25), people = Number(__ENV.PEOPLE || 1000);
export const options = { ...common, setupTimeout: '180s',
  thresholds: { http_req_failed: [{ threshold: 'rate<0.10', abortOnFail: true, delayAbortEval: '10s' }], dropped_iterations: [{ threshold: 'count<20000', abortOnFail: true }] },
  scenarios: Object.fromEntries(rates.map((rate, i) => [`r${String(rate).padStart(5, '0')}`, { executor: 'constant-arrival-rate', rate, timeUnit: '1s', duration: `${step}s`, startTime: `${i * step}s`, preAllocatedVUs: i ? 0 : people, maxVUs: people, gracefulStop: '0s' }])) };
export function setup() {
  const jsonHeaders = { 'Content-Type': 'application/json' }, tokens = [];
  const csrf = http.get(`${BASE}/api/auth/csrf`, { responseType: 'text' }).json('token');
  for (let i = 0; i < people; i += 10) {
    const r = http.batch(Array.from({ length: 10 }, (_, j) => ['POST', `${BASE}/api/auth/login`, JSON.stringify({ username: person(i + j).username, password: __ENV.PERF_PASSWORD }),
      { headers: { ...jsonHeaders, 'X-XSRF-TOKEN': csrf }, cookies: { 'XSRF-TOKEN': { value: csrf, replace: true } }, responseType: 'text', tags: { name: 'setup login' } }]));
    r.forEach((x) => tokens.push(x.status === 200 ? x.json('accessToken') : null));
  }
  const missing = tokens.filter((t) => !t).length;
  if (missing) throw new Error(`${missing} logins failed`);
  return tokens;
}
export default function (tokens) {
  const n = (exec.vu.idInTest - 1) % people, p = person(n);
  setSession({ p, csrf: '', token: tokens[n], at: Date.now() });
  onePage(p);
}
