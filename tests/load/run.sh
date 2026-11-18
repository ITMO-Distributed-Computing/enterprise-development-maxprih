#!/usr/bin/env bash
# Runs the load model. MODE=baseline is the default; MODE=fault is used together with failures.sh.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
cd "$ROOT"
mkdir -p tests/results

MODE="${MODE:-baseline}"
RATE="${RATE:-5}"
if [[ "$MODE" == "baseline" ]]; then
  DURATION="${DURATION:-2m}"
  VUS="${VUS:-20}"
  EVENT_TIMEOUT="${EVENT_TIMEOUT:-30}"
else
  DURATION="${DURATION:-6m}"
  VUS="${VUS:-50}"
  EVENT_TIMEOUT="${EVENT_TIMEOUT:-180}"
fi
SUMMARY="${SUMMARY:-tests/results/${MODE}.json}"

exec k6 run tests/load/bookstore.js \
  --batch-per-host 20 \
  -e "BASE_URL=${BASE_URL:-http://localhost:8080}" \
  -e "MODE=${MODE}" \
  -e "RATE=${RATE}" \
  -e "DURATION=${DURATION}" \
  -e "VUS=${VUS}" \
  -e "EVENT_TIMEOUT=${EVENT_TIMEOUT}" \
  -e "MIX=${MIX:-60,15,20,5}" \
  -e "SUMMARY=${SUMMARY}" \
  -e "KC_ADMIN_USER=${KC_ADMIN_USER:-admin}" \
  -e "KC_ADMIN_PASSWORD=${KC_ADMIN_PASSWORD:-admin}"
