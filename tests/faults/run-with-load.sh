#!/usr/bin/env bash
# Runs the load in fault mode and injects one failure a minute after the scenario starts.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
cd "$ROOT"

TARGET="${1:-}"
KIND="${2:-restart}"
if [[ -z "$TARGET" ]]; then
  echo "Usage: $0 <target> [restart|pause]" >&2
  exit 1
fi

mkdir -p tests/results
STAMP="$(date +%Y%m%d-%H%M%S)"
SUMMARY="tests/results/${TARGET}-${KIND}-${STAMP}.json"
LOG="tests/results/${TARGET}-${KIND}-${STAMP}.log"

MODE=fault \
  DURATION="${DURATION:-6m}" \
  VUS="${VUS:-50}" \
  RATE="${RATE:-5}" \
  EVENT_TIMEOUT="${EVENT_TIMEOUT:-180}" \
  SUMMARY="$SUMMARY" \
  tests/load/run.sh > >(tee -a "${LOG}") 2>&1 &
K6_PID=$!

cleanup() {
  if kill -0 "$K6_PID" 2>/dev/null; then
    kill "$K6_PID" 2>/dev/null || true
    wait "$K6_PID" 2>/dev/null || true
  fi
}
trap cleanup INT TERM

sleep "${FAULT_AFTER:-60}"
if ! kill -0 "$K6_PID" 2>/dev/null; then
  wait "$K6_PID"
  exit $?
fi

set +e
tests/faults/failures.sh --target "$TARGET" --kind "$KIND" --duration "${FAULT_HOLD:-60}" 2>&1 | tee -a "$LOG"
FAULT_STATUS=${PIPESTATUS[0]}
set -e

wait "$K6_PID"
K6_STATUS=$?
log_line() { printf '==> %s\n' "$*" | tee -a "$LOG"; }
log_line "k6 exit ${K6_STATUS}, fault exit ${FAULT_STATUS}, summary ${SUMMARY}"
if [[ "$K6_STATUS" != "0" || "$FAULT_STATUS" != "0" ]]; then
  exit 1
fi
