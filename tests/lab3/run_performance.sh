#!/usr/bin/env bash
# Runs the Lab 3 performance experiment across multiple load levels (RATE scenarios/s),
# collecting k6 latency/RPS metrics and Prometheus cAdvisor CPU/RAM metrics per step.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
cd "$ROOT"

ulimit -n 65536 2>/dev/null || ulimit -n 10240 2>/dev/null || true

OUT_DIR="${OUT_DIR:-tests/results/lab3}"
PROM_URL="${PROM_URL:-http://localhost:9090}"
BASE_URL="${BASE_URL:-http://localhost:8080}"
WARMUP="${WARMUP:-20s}"
DURATION="${DURATION:-60s}"
COOLDOWN="${COOLDOWN:-15}"
RATES="${RATES:-5 50 150 300 450 600 750}"
AGGREGATE_ONLY=0

while [[ $# -gt 0 ]]; do
  case "$1" in
    --rates) RATES="$2"; shift 2 ;;
    --warmup) WARMUP="$2"; shift 2 ;;
    --duration) DURATION="$2"; shift 2 ;;
    --cooldown) COOLDOWN="$2"; shift 2 ;;
    --aggregate-only) AGGREGATE_ONLY=1; shift ;;
    *) echo "Unknown arg: $1" >&2; exit 1 ;;
  esac
done

mkdir -p "$OUT_DIR"

log() { printf '==> [%s] %s\n' "$(date +%H:%M:%S)" "$*"; }

duration_to_sec() {
  python3 -c '
import re, sys
s = sys.argv[1].strip()
m = re.match(r"^(\d+(?:\.\d+)?)(ms|s|m|h)?$", s)
n = float(m.group(1))
u = m.group(2) or "s"
mult = {"ms": 0.001, "s": 1.0, "m": 60.0, "h": 3600.0}[u]
print(int(round(n * mult)))
' "$1"
}

check_prereqs() {
  log "Checking API and Prometheus cAdvisor metrics"
  curl -sf "${BASE_URL}/api/books" >/dev/null
  curl -sf "${PROM_URL}/-/ready" >/dev/null
  local c_count
  c_count="$(curl -sf --get "${PROM_URL}/api/v1/query" \
    --data-urlencode 'query=count(last_over_time(container_memory_working_set_bytes{namespace="bookstore",container=~"nginx|api-gateway|book-service|cart-service|postgres|rabbitmq|redis|keycloak"}[30s]))' \
    | python3 -c 'import json,sys; r=json.load(sys.stdin)["data"]["result"]; print(int(float(r[0]["value"][1])) if r else 0)')"
  if [[ "$c_count" -lt 8 ]]; then
    echo "Expected cAdvisor metrics for bookstore components, got count=${c_count}" >&2
    exit 1
  fi
  log "Prerequisites OK (cAdvisor bookstore component containers=${c_count})"
}

wait_stable() {
  kubectl -n bookstore rollout status deploy/book-service --timeout=120s >/dev/null
  kubectl -n bookstore rollout status deploy/cart-service --timeout=120s >/dev/null
  kubectl -n bookstore rollout status deploy/api-gateway --timeout=120s >/dev/null
  kubectl -n bookstore rollout status deploy/keycloak --timeout=120s >/dev/null
}

run_step() {
  local rate="$1"
  local dur_sec
  dur_sec="$(duration_to_sec "$DURATION")"

  local vus max_vus buyers
  read -r vus max_vus buyers < <(python3 -c '
import math, sys
r = float(sys.argv[1])
vus = min(220, max(30, int(math.ceil(r * 0.5))))
max_vus = min(650, max(80, int(math.ceil(r * 1.1))))
buyers = max_vus + 16
print(vus, max_vus, buyers)
' "$rate")

  local k6_json="${OUT_DIR}/perf_k6_rate_${rate}.json"
  local prom_json="${OUT_DIR}/perf_prom_rate_${rate}.json"
  local step_json="${OUT_DIR}/perf_step_${rate}.json"
  local log_file="${OUT_DIR}/perf_rate_${rate}.log"

  log "Step RATE=${rate} scenarios/s (WARMUP=${WARMUP}, DURATION=${DURATION}, VUS=${vus}, MAX_VUS=${max_vus}, BUYERS=${buyers})"
  local wall_start
  wall_start="$(python3 -c 'import time; print(f"{time.time():.3f}")')"

  set +e
  MODE=perf \
    BASE_URL="$BASE_URL" \
    RATE="$rate" \
    WARMUP="$WARMUP" \
    DURATION="$DURATION" \
    VUS="$vus" \
    MAX_VUS="$max_vus" \
    BUYERS="$buyers" \
    EVENT_TIMEOUT=30 \
    SUMMARY="$k6_json" \
    tests/load/run.sh >"$log_file" 2>&1
  local k6_exit=$?
  set -e

  if [[ ! -f "$k6_json" ]]; then
    echo "ERROR: k6 did not produce summary ${k6_json} (exit=${k6_exit})" >&2
    tail -n 40 "$log_file" >&2 || true
    exit 1
  fi

  local start_epoch end_epoch
  start_epoch="$(grep -oE 'MEASURE_START_EPOCH=[0-9]+(\.[0-9]+)?' "$log_file" | head -n 1 | cut -d= -f2 || true)"
  if [[ -z "$start_epoch" ]]; then
    local warmup_sec
    warmup_sec="$(duration_to_sec "$WARMUP")"
    start_epoch="$(python3 -c 'import sys; print(f"{float(sys.argv[1]) + float(sys.argv[2]) + 5.0:.3f}")' "$wall_start" "$warmup_sec")"
  fi
  end_epoch="$(python3 -c 'import sys; print(f"{float(sys.argv[1]) + float(sys.argv[2]):.3f}")' "$start_epoch" "$dur_sec")"

  # Wait for a post-end_epoch cAdvisor housekeeping sample (~15s in k3s)
  sleep 18

  python3 tests/lab3/prom_collect.py \
    --prom-url "$PROM_URL" \
    --start "$start_epoch" \
    --end "$end_epoch" \
    --step 5 \
    --out "$prom_json"

  python3 - "$k6_json" "$prom_json" "$step_json" "$k6_exit" "$start_epoch" "$end_epoch" "$dur_sec" <<'PY'
import json, sys

k6_path, prom_path, out_path, k6_exit, start_ts, end_ts, dur_sec = (
    sys.argv[1], sys.argv[2], sys.argv[3], int(sys.argv[4]), float(sys.argv[5]), float(sys.argv[6]), float(sys.argv[7])
)
k6 = json.load(open(k6_path, encoding="utf-8"))
prom = json.load(open(prom_path, encoding="utf-8"))
metrics = k6.get("metrics", {})

m_reqs = metrics.get("measure_reqs", {}).get("values", {})
m_fail = metrics.get("measure_req_failed", {}).get("values", {})
m_dur = metrics.get("measure_req_duration", {}).get("values", {})
m_iter = metrics.get("measure_iterations", {}).get("values", {})
dropped = metrics.get("dropped_iterations", {}).get("values", {})
data_err = metrics.get("data_errors", {}).get("values", {})
ctrl = metrics.get("control_passed", {}).get("values", {})

req_count = int(m_reqs.get("count", 0))
failed_rate = float(m_fail.get("rate", 0.0))
actual_rps = req_count / dur_sec if dur_sec > 0 else 0.0
ok_rps = actual_rps * (1.0 - failed_rate)
iter_count = int(m_iter.get("count", 0))
iter_rate = iter_count / dur_sec if dur_sec > 0 else 0.0

combined = {
    "rate_scenarios_s": k6.get("lab3_meta", {}).get("rate"),
    "warmup": k6.get("lab3_meta", {}).get("warmup"),
    "duration_sec": dur_sec,
    "vus": k6.get("lab3_meta", {}).get("vus"),
    "max_vus": k6.get("lab3_meta", {}).get("max_vus"),
    "k6_exit_code": k6_exit,
    "measure_start_ts": start_ts,
    "measure_end_ts": end_ts,
    "k6": {
        "req_count": req_count,
        "actual_rps": round(actual_rps, 3),
        "ok_rps": round(ok_rps, 3),
        "iter_count": iter_count,
        "iter_rate_s": round(iter_rate, 3),
        "failed_count": int(m_fail.get("passes", 0)),
        "failed_rate_pct": round(failed_rate * 100.0, 4),
        "dropped_iterations": int(dropped.get("count", 0)),
        "data_errors": int(data_err.get("count", 0)),
        "control_passed": bool(ctrl.get("rate", 0) == 1),
        "latency_avg_ms": round(float(m_dur.get("avg", 0.0)), 3),
        "latency_p50_ms": round(float(m_dur.get("p(50)", m_dur.get("med", 0.0))), 3),
        "latency_p90_ms": round(float(m_dur.get("p(90)", 0.0)), 3),
        "latency_p95_ms": round(float(m_dur.get("p(95)", 0.0)), 3),
        "latency_p99_ms": round(float(m_dur.get("p(99)", 0.0)), 3),
        "latency_max_ms": round(float(m_dur.get("max", 0.0)), 3),
    },
    "prometheus": prom,
}
with open(out_path, "w", encoding="utf-8") as fh:
    json.dump(combined, fh, indent=2, ensure_ascii=False)

k = combined["k6"]
t = prom["total"]
print(
    f"  -> RATE={combined['rate_scenarios_s']}/s: RPS={k['actual_rps']:.1f} (ok={k['ok_rps']:.1f}), "
    f"err={k['failed_rate_pct']:.2f}%, dropped={k['dropped_iterations']}, "
    f"avg={k['latency_avg_ms']:.1f}ms p50={k['latency_p50_ms']:.1f}ms "
    f"p95={k['latency_p95_ms']:.1f}ms p99={k['latency_p99_ms']:.1f}ms, "
    f"CPU={t['cpu_avg_cores']:.2f} cores, RAM={t['ram_avg_mib']:.0f} MiB"
)
PY
}

aggregate_csv() {
  python3 - "$OUT_DIR" <<'PY'
import csv, glob, json, os, sys

out_dir = sys.argv[1]
components = ["nginx", "api-gateway", "book-service", "cart-service", "postgres", "rabbitmq", "redis", "keycloak"]
files = sorted(glob.glob(os.path.join(out_dir, "perf_step_*.json")))
rows = []
for path in files:
    d = json.load(open(path, encoding="utf-8"))
    k = d["k6"]
    p = d["prometheus"]
    row = {
        "rate_scenarios_s": d["rate_scenarios_s"],
        "actual_rps": k["actual_rps"],
        "ok_rps": k["ok_rps"],
        "iter_rate_s": k["iter_rate_s"],
        "req_count": k["req_count"],
        "failed_count": k["failed_count"],
        "failed_rate_pct": k["failed_rate_pct"],
        "dropped_iterations": k["dropped_iterations"],
        "data_errors": k["data_errors"],
        "latency_avg_ms": k["latency_avg_ms"],
        "latency_p50_ms": k["latency_p50_ms"],
        "latency_p90_ms": k["latency_p90_ms"],
        "latency_p95_ms": k["latency_p95_ms"],
        "latency_p99_ms": k["latency_p99_ms"],
        "latency_max_ms": k["latency_max_ms"],
        "cpu_total_cores": p["total"]["cpu_avg_cores"],
        "cpu_total_max_cores": p["total"]["cpu_max_cores"],
        "ram_total_mib": p["total"]["ram_avg_mib"],
        "ram_total_max_mib": p["total"]["ram_max_mib"],
    }
    for comp in components:
        c = p["components"].get(comp, {})
        key = comp.replace("-", "_")
        row[f"cpu_{key}_cores"] = c.get("cpu_avg_cores", 0.0)
        row[f"ram_{key}_mib"] = c.get("ram_avg_mib", 0.0)
    rows.append(row)

rows.sort(key=lambda r: float(r["rate_scenarios_s"]))
if not rows:
    print("No perf_step_*.json files found", file=sys.stderr)
    sys.exit(1)

csv_path = os.path.join(out_dir, "performance_summary.csv")
with open(csv_path, "w", newline="", encoding="utf-8") as fh:
    writer = csv.DictWriter(fh, fieldnames=list(rows[0].keys()))
    writer.writeheader()
    writer.writerows(rows)
print(f"Wrote {len(rows)} rows to {csv_path}")
PY
}

if [[ "$AGGREGATE_ONLY" == "1" ]]; then
  aggregate_csv
  exit 0
fi

check_prereqs

for rate in $RATES; do
  wait_stable
  run_step "$rate"
  log "Cooldown ${COOLDOWN}s..."
  sleep "$COOLDOWN"
done

aggregate_csv
log "Performance experiment completed"
