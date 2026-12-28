#!/bin/bash
# One measured run: run.sh <label> <script.js> [KEY=VALUE ...]   Results go to k6/results/raw/<label>.*
# Records k6 (every request), JVM/Tomcat/Hikari/MySQL/CPU every 2 s, and the statements MySQL ran.
set -u
K="$(cd "$(dirname "$0")/.." && pwd)"; S=${PERF_WORK:?}; L=$1; JS=$2; shift 2
R="$K/results/raw"; mkdir -p "$R"; source "$S/secrets.env"
Q="/usr/local/mysql/bin/mysql --no-defaults -uroot -h127.0.0.1 -P3317"
$Q -e "TRUNCATE performance_schema.events_statements_summary_by_digest"
java -cp "$S/lib:$(ls "$S"/lib/mysql*.jar)" Sampler "$R/$L.sys.csv" 9399 3317 "$(lsof -tnP -iTCP:8099 -sTCP:LISTEN)" "$(cat "$S/mysql/m.pid")" 2>"$R/$L.sampler.err" &
sleep 3
E=(); for x in "$@"; do E+=(-e "$x"); done
caffeinate -i k6 run -q --summary-export "$R/$L.summary.json" --out csv="$R/$L.csv.gz" -e PERF_PASSWORD="$PERF_PASSWORD" "${E[@]}" "$K/scripts/$JS" > "$R/$L.k6.txt" 2>&1
echo "$L exit=$? $(grep -E 'http_reqs\.|http_req_failed\.|http_req_duration\.' "$R/$L.k6.txt" | tr -s ' .' | tr '\n' ' ' | cut -c1-330)" | tee -a "$R/runs.log"
sleep 3; touch "$R/$L.sys.csv.stop"; sleep 2.5
$Q -e "SELECT DIGEST_TEXT, COUNT_STAR, ROUND(SUM_TIMER_WAIT/1e9,1) total_ms, ROUND(AVG_TIMER_WAIT/1e9,2) avg_ms, ROUND(QUANTILE_95/1e9,2) p95_ms, ROUND(MAX_TIMER_WAIT/1e9,1) max_ms, ROUND(SUM_LOCK_TIME/1e9,1) lock_ms, SUM_ROWS_EXAMINED ex, SUM_ROWS_SENT sent, SUM_NO_INDEX_USED no_idx, SUM_ERRORS err FROM performance_schema.events_statements_summary_by_digest WHERE SCHEMA_NAME='evergreen_perf' ORDER BY SUM_TIMER_WAIT DESC LIMIT 40" > "$R/$L.sql.tsv"
