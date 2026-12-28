#!/bin/bash
# Fills the LOAD TEST database. Usage: PERF_PASSWORD=... k6/seed/seed.sh [port]   (default 3317)
# It only accepts a database named evergreen_perf, never on port 3306.
set -euo pipefail
PORT=${1:-3317}; [ "$PORT" != 3306 ] || { echo "Port 3306 is the real MySQL. Stopped."; exit 1; }
HASH=$(htpasswd -bnBC 12 "" "$PERF_PASSWORD" | tr -d ':\n' | sed 's/^\$2y/$2a/')
sed "s#__HASH__#$HASH#" "$(dirname "$0")/seed.sql" | /usr/local/mysql/bin/mysql --no-defaults -uroot -h127.0.0.1 -P"$PORT" evergreen_perf
for s in $(seq 1 20); do echo "CALL prepare_academic_year($s,'2027-2028','2027-28','2027-06-01','2028-05-31','2026-2027');"; done | /usr/local/mysql/bin/mysql --no-defaults -uroot -h127.0.0.1 -P"$PORT" evergreen_perf > /dev/null
