#!/usr/bin/env bash
# Runs the load model. MODE=baseline is the default; MODE=fault is used together with failures.sh.
# Lab 3 adds MODE=perf and MODE=avail with optional WARMUP, MAX_VUS and BUYERS overrides.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
cd "$ROOT"
mkdir -p tests/results

MODE="${MODE:-baseline}"
RATE="${RATE:-5}"
WARMUP="${WARMUP:-0s}"
if [[ "$MODE" == "baseline" ]]; then
  DURATION="${DURATION:-2m}"
  VUS="${VUS:-20}"
  EVENT_TIMEOUT="${EVENT_TIMEOUT:-30}"
elif [[ "$MODE" == "perf" ]]; then
  DURATION="${DURATION:-60s}"
  VUS="${VUS:-40}"
  EVENT_TIMEOUT="${EVENT_TIMEOUT:-30}"
elif [[ "$MODE" == "avail" ]]; then
  DURATION="${DURATION:-180s}"
  VUS="${VUS:-50}"
  EVENT_TIMEOUT="${EVENT_TIMEOUT:-120}"
else
  DURATION="${DURATION:-6m}"
  VUS="${VUS:-50}"
  EVENT_TIMEOUT="${EVENT_TIMEOUT:-180}"
fi
SUMMARY="${SUMMARY:-tests/results/${MODE}.json}"
mkdir -p "$(dirname "$SUMMARY")"

ARGS=(
  run tests/load/bookstore.js
  --batch-per-host 20
  -e "BASE_URL=${BASE_URL:-http://localhost:8080}"
  -e "MODE=${MODE}"
  -e "RATE=${RATE}"
  -e "WARMUP=${WARMUP}"
  -e "DURATION=${DURATION}"
  -e "VUS=${VUS}"
  -e "EVENT_TIMEOUT=${EVENT_TIMEOUT}"
  -e "MIX=${MIX:-60,15,20,5}"
  -e "SUMMARY=${SUMMARY}"
  -e "KC_ADMIN_USER=${KC_ADMIN_USER:-admin}"
  -e "KC_ADMIN_PASSWORD=${KC_ADMIN_PASSWORD:-admin}"
)
if [[ -n "${MAX_VUS:-}" ]]; then
  ARGS+=(-e "MAX_VUS=${MAX_VUS}")
fi
if [[ -n "${BUYERS:-}" ]]; then
  ARGS+=(-e "BUYERS=${BUYERS}")
fi

exec k6 "${ARGS[@]}"
