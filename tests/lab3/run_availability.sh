#!/usr/bin/env bash
# Runs the Lab 3 availability experiment across failure intensities in two regimes:
#   - baseline (k=0): shared origin point (lambda = 0)
#   - restart (k=1,2,4,6): deterministic rotation of single-pod restarts across replicated/failover components
#   - pause (k=1,2,3,4): full book-service scale-to-0 outages held for 10s
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
cd "$ROOT"

ulimit -n 65536 2>/dev/null || ulimit -n 10240 2>/dev/null || true

NS="${NS:-bookstore}"
OUT_DIR="${OUT_DIR:-tests/results/lab3}"
BASE_URL="${BASE_URL:-http://localhost:8080}"
RATE="${RATE:-15}"
WARMUP="${WARMUP:-15s}"
DURATION="${DURATION:-180s}"
DURATION_SEC="${DURATION_SEC:-180}"
VUS="${VUS:-50}"
MAX_VUS="${MAX_VUS:-160}"
EVENT_TIMEOUT="${EVENT_TIMEOUT:-120}"
PAUSE_HOLD="${PAUSE_HOLD:-10}"
ONLY_SERIES="${ONLY_SERIES:-all}"
AGGREGATE_ONLY=0
REPROCESS_EXISTING=0

while [[ $# -gt 0 ]]; do
  case "$1" in
    --series) ONLY_SERIES="$2"; shift 2 ;;
    --aggregate-only) AGGREGATE_ONLY=1; shift ;;
    --reprocess-existing) REPROCESS_EXISTING=1; shift ;;
    *) echo "Unknown arg: $1" >&2; exit 1 ;;
  esac
done

mkdir -p "$OUT_DIR"

log() { printf '==> [%s] %s\n' "$(date +%H:%M:%S)" "$*"; }

CURRENT_K6_PID=""
cleanup_on_exit() {
  if [[ -n "$CURRENT_K6_PID" ]] && kill -0 "$CURRENT_K6_PID" 2>/dev/null; then
    kill "$CURRENT_K6_PID" 2>/dev/null || true
    wait "$CURRENT_K6_PID" 2>/dev/null || true
  fi
  local cur_rep
  cur_rep="$(kubectl -n "$NS" get deploy book-service -o jsonpath='{.spec.replicas}' 2>/dev/null || echo 2)"
  if [[ "$cur_rep" != "2" ]]; then
    kubectl -n "$NS" scale deploy/book-service --replicas=2 >/dev/null 2>&1 || true
  fi
}
trap cleanup_on_exit EXIT INT TERM

ready_pod() {
  local selector="$1"
  kubectl -n "$NS" get pods -l "$selector" -o json | python3 -c '
import json, sys
for pod in json.load(sys.stdin).get("items", []):
    ready = any(c.get("type") == "Ready" and c.get("status") == "True" for c in pod.get("status", {}).get("conditions", []))
    if ready:
        print(pod["metadata"]["name"])
        break
'
}

patroni_json() {
  local pod
  pod="$(ready_pod app=postgres)"
  [[ -n "$pod" ]] || return 1
  kubectl -n "$NS" exec "$pod" -- curl -sf http://127.0.0.1:8008/cluster
}

postgres_leader_pod() {
  patroni_json | python3 -c '
import json, sys
members = json.load(sys.stdin)["members"]
print(next(m["name"] for m in members if m.get("role") == "leader"))
'
}

select_target_pod() {
  local target="$1"
  case "$target" in
    gateway) ready_pod app=api-gateway ;;
    book-service) ready_pod app=book-service ;;
    cart-service) ready_pod app=cart-service ;;
    postgres-primary) postgres_leader_pod ;;
    *) echo "Unsupported restart target: $target" >&2; return 1 ;;
  esac
}

wait_cluster_clean() {
  log "Verifying cluster health and event drain"
  kubectl -n "$NS" scale deploy/book-service --replicas=2 >/dev/null
  kubectl -n "$NS" rollout status statefulset/postgres --timeout=180s >/dev/null
  kubectl -n "$NS" rollout status statefulset/rabbitmq --timeout=180s >/dev/null
  kubectl -n "$NS" rollout status deploy/redis --timeout=120s >/dev/null
  kubectl -n "$NS" rollout status deploy/keycloak --timeout=180s >/dev/null
  kubectl -n "$NS" rollout status deploy/book-service --timeout=180s >/dev/null
  kubectl -n "$NS" rollout status deploy/cart-service --timeout=180s >/dev/null
  kubectl -n "$NS" rollout status deploy/api-gateway --timeout=180s >/dev/null
  kubectl -n "$NS" rollout status deploy/nginx --timeout=120s >/dev/null

  local ok=0
  for _ in $(seq 1 30); do
    local pjson
    pjson="$(patroni_json 2>/dev/null || true)"
    if [[ -n "$pjson" ]] && printf '%s' "$pjson" | python3 -c '
import json, sys
members = json.load(sys.stdin)["members"]
leaders = sum(1 for m in members if m.get("role") == "leader")
running = sum(1 for m in members if m.get("state") in ("running", "streaming"))
sync = sum(1 for m in members if m.get("role") == "sync_standby")
sys.exit(0 if leaders == 1 and running == 3 and sync >= 1 else 1)
'; then
      ok=1
      break
    fi
    sleep 3
  done
  if [[ "$ok" != "1" ]]; then
    echo "Patroni did not converge to 1 leader + 2 streaming replicas with sync_standby" >&2
    patroni_json || true
    exit 1
  fi

  local r_ok=0
  for _ in $(seq 1 20); do
    local members
    members="$(kubectl -n "$NS" exec rabbitmq-0 -- rabbitmqctl list_queues name type members --quiet 2>/dev/null | awk '$1 == "cart.book.events"' || true)"
    local mcount
    mcount="$(grep -o 'rabbit@' <<<"$members" | wc -l | tr -d ' ')"
    if [[ "$mcount" == "3" ]]; then
      r_ok=1
      break
    fi
    sleep 3
  done
  if [[ "$r_ok" != "1" ]]; then
    echo "RabbitMQ quorum queue does not have 3 members" >&2
    exit 1
  fi

  local d_ok=0
  for _ in $(seq 1 30); do
    local leader unpub queued dlq
    leader="$(postgres_leader_pod 2>/dev/null || true)"
    unpub="$(kubectl -n "$NS" exec "$leader" -- psql -U postgres -d bookstore_books -tAc "SELECT count(*) FROM outbox_events WHERE published_at IS NULL" 2>/dev/null | tr -d '[:space:]' || echo "?")"
    queued="$(kubectl -n "$NS" exec rabbitmq-0 -- rabbitmqctl list_queues name messages --quiet 2>/dev/null | awk '$1 == "cart.book.events" {print $2}' || echo "?")"
    dlq="$(kubectl -n "$NS" exec rabbitmq-0 -- rabbitmqctl list_queues name messages --quiet 2>/dev/null | awk '$1 == "cart.book.events.dlq" {print $2}' || echo "?")"
    if [[ "$unpub" == "0" && "$queued" == "0" ]]; then
      if [[ -n "$dlq" && "$dlq" != "0" ]]; then
        echo "WARNING: DLQ has ${dlq} messages" >&2
      fi
      d_ok=1
      break
    fi
    sleep 3
  done
  if [[ "$d_ok" != "1" ]]; then
    echo "Outbox or queue did not drain in time" >&2
    exit 1
  fi
  log "Cluster healthy (Patroni 1+2, RabbitMQ 3/3, outbox=0, queue=0)"
}

sleep_until_epoch() {
  local target_epoch="$1"
  python3 -c '
import sys, time
rem = float(sys.argv[1]) - time.time()
if rem > 0:
    time.sleep(rem)
' "$target_epoch"
}

postprocess_case() {
  local series="$1" count="$2" dur_sec="$3" start_epoch="$4" k6_json="$5" log_file="$6" events_jsonl="$7" out_json="$8" k6_exit="$9" dlq_after="${10}"
  python3 - "$series" "$count" "$dur_sec" "$start_epoch" "$k6_json" "$log_file" "$events_jsonl" "$out_json" "$k6_exit" "$dlq_after" <<'PY'
import json, re, sys

(
    series, count_s, dur_s, start_s, k6_path, log_path, events_path, out_path, k6_exit_s, dlq_s
) = sys.argv[1:11]
count = int(count_s)
dur_sec = int(dur_s)
start_epoch = float(start_s)
k6_exit = int(k6_exit_s)
dlq_after = int(dlq_s)

k6 = json.load(open(k6_path, encoding="utf-8"))
metrics = k6.get("metrics", {})
m_reqs = metrics.get("measure_reqs", {}).get("values", {})
m_fail = metrics.get("measure_req_failed", {}).get("values", {})
m_dur = metrics.get("measure_req_duration", {}).get("values", {})
m_iter = metrics.get("measure_iterations", {}).get("values", {})
probe_up_m = metrics.get("probe_up", {}).get("values", {})
dropped = metrics.get("dropped_iterations", {}).get("values", {})
data_err = metrics.get("data_errors", {}).get("values", {})
ctrl = metrics.get("control_passed", {}).get("values", {})

events = []
with open(events_path, encoding="utf-8") as ef:
    for line in ef:
        line = line.strip()
        if line:
            events.append(json.loads(line))

probe_by_iter = {}
req_fails_by_sec = {}
probe_re = re.compile(r"PROBE_TICK sec=(\d+) iter=(\d+) books=(\d+) cart=(\d+) up=([01])")
fail_re = re.compile(r"REQ_FAIL sec=(\d+) status=(\d+)")
with open(log_path, encoding="utf-8") as lf:
    for line in lf:
        pm = probe_re.search(line)
        if pm:
            it = int(pm.group(2))
            if 0 <= it < dur_sec:
                probe_by_iter[it] = {
                    "sec": int(pm.group(1)),
                    "iter": it,
                    "books": int(pm.group(3)),
                    "cart": int(pm.group(4)),
                    "up": int(pm.group(5)),
                }
        fm = fail_re.search(line)
        if fm:
            s = int(fm.group(1))
            req_fails_by_sec[s] = req_fails_by_sec.get(s, 0) + 1

req_count = int(m_reqs.get("count", 0))
failed_count = int(m_fail.get("passes", 0))
failed_rate = float(m_fail.get("rate", 0.0))
k_req = 1.0 - failed_rate
avg_rps = req_count / dur_sec if dur_sec > 0 else 45.0
sec_fail_threshold = max(2, int(round(avg_rps * 0.05)))

# Evaluate strictly dur_sec (180) 1-second slots [0..dur_sec-1] aligned to slot 0 timestamp
base_sec = probe_by_iter[0]["sec"] if 0 in probe_by_iter else int(round(start_epoch))
t_total_s = dur_sec
t_down_s = 0
t_down_probe_only = 0
for slot in range(dur_sec):
    tick = probe_by_iter.get(slot)
    sec_epoch = base_sec + slot
    probe_bad = (tick is not None and tick["up"] == 0)
    stream_bad = req_fails_by_sec.get(sec_epoch, 0) > sec_fail_threshold
    if probe_bad:
        t_down_probe_only += 1
    if probe_bad or stream_bad:
        t_down_s += 1

t_up_s = t_total_s - t_down_s
k_g = t_up_s / t_total_s if t_total_s > 0 else 0.0
k_g_probe_only = (t_total_s - t_down_probe_only) / t_total_s if t_total_s > 0 else 0.0
lambda_per_min = count / (dur_sec / 60.0)
mtbf_s = (t_up_s / count) if count > 0 else None
mttr_s = (t_down_s / count) if count > 0 else 0.0

result = {
    "series": series,
    "fault_count": count,
    "duration_sec": dur_sec,
    "lambda_per_min": round(lambda_per_min, 4),
    "measure_start_ts": start_epoch,
    "k6_exit_code": k6_exit,
    "dlq_after": dlq_after,
    "fault_events": events,
    "metrics": {
        "req_count": req_count,
        "failed_count": failed_count,
        "error_rate_pct": round(failed_rate * 100.0, 4),
        "k_req": round(k_req, 6),
        "t_total_s": t_total_s,
        "t_up_s": t_up_s,
        "t_down_s": t_down_s,
        "t_down_probe_only_s": t_down_probe_only,
        "k_g": round(k_g, 6),
        "k_g_probe_only": round(k_g_probe_only, 6),
        "probe_up_k6_rate": round(float(probe_up_m.get("rate", 0.0)), 6),
        "mtbf_s": round(mtbf_s, 2) if mtbf_s is not None else None,
        "mttr_s": round(mttr_s, 2),
        "sec_fail_threshold": sec_fail_threshold,
        "iter_count": int(m_iter.get("count", 0)),
        "dropped_iterations": int(dropped.get("count", 0)),
        "data_errors": int(data_err.get("count", 0)),
        "control_passed": bool(ctrl.get("rate", 0) == 1),
        "latency_avg_ms": round(float(m_dur.get("avg", 0.0)), 3),
        "latency_p50_ms": round(float(m_dur.get("p(50)", m_dur.get("med", 0.0))), 3),
        "latency_p95_ms": round(float(m_dur.get("p(95)", 0.0)), 3),
        "latency_p99_ms": round(float(m_dur.get("p(99)", 0.0)), 3),
    },
}

with open(out_path, "w", encoding="utf-8") as fh:
    json.dump(result, fh, indent=2, ensure_ascii=False)

m = result["metrics"]
print(
    f"  -> {series} k={count} (lambda={result['lambda_per_min']:.2f}/min): "
    f"reqs={m['req_count']}, fail={m['failed_count']} ({m['error_rate_pct']:.2f}%), "
    f"K_req={m['k_req']:.4f}, T_down={m['t_down_s']}s/{m['t_total_s']}s, K_g={m['k_g']:.4f}, "
    f"MTTR={m['mttr_s']:.1f}s, data_errors={m['data_errors']}, dropped={m['dropped_iterations']}, k6_exit={k6_exit}"
)
PY
}

run_case() {
  local series="$1"
  local count="$2"
  local offsets="$3"

  wait_cluster_clean

  local k6_json="${OUT_DIR}/avail_k6_${series}_k${count}.json"
  local out_json="${OUT_DIR}/avail_${series}_k${count}.json"
  local events_jsonl="${OUT_DIR}/avail_events_${series}_k${count}.jsonl"
  local log_file="${OUT_DIR}/avail_${series}_k${count}.log"
  : > "$events_jsonl"
  : > "$log_file"

  log "Starting availability run: series=${series}, k=${count} (RATE=${RATE}/s, WARMUP=${WARMUP}, DURATION=${DURATION})"
  MODE=avail \
    BASE_URL="$BASE_URL" \
    RATE="$RATE" \
    WARMUP="$WARMUP" \
    DURATION="$DURATION" \
    VUS="$VUS" \
    MAX_VUS="$MAX_VUS" \
    BUYERS="$((MAX_VUS + 16))" \
    EVENT_TIMEOUT="$EVENT_TIMEOUT" \
    SUMMARY="$k6_json" \
    tests/load/run.sh >"$log_file" 2>&1 &
  CURRENT_K6_PID=$!

  local start_epoch=""
  for _ in $(seq 1 300); do
    if ! kill -0 "$CURRENT_K6_PID" 2>/dev/null; then
      echo "ERROR: k6 exited before MEASURE_START_EPOCH" >&2
      tail -n 40 "$log_file" >&2 || true
      exit 1
    fi
    start_epoch="$(grep -oE 'MEASURE_START_EPOCH=[0-9]+(\.[0-9]+)?' "$log_file" | head -n 1 | cut -d= -f2 || true)"
    if [[ -n "$start_epoch" ]]; then
      break
    fi
    sleep 0.5
  done
  if [[ -z "$start_epoch" ]]; then
    echo "ERROR: timed out waiting for MEASURE_START_EPOCH" >&2
    exit 1
  fi
  log "Measurement window started at epoch=${start_epoch}"

  if [[ "$series" == "restart" && "$count" -gt 0 ]]; then
    local targets=(book-service cart-service gateway postgres-primary book-service cart-service)
    local idx=0
    for off in $offsets; do
      local target="${targets[$idx]}"
      local target_epoch
      target_epoch="$(python3 -c 'import sys; print(f"{float(sys.argv[1]) + float(sys.argv[2]):.3f}")' "$start_epoch" "$off")"
      sleep_until_epoch "$target_epoch"
      local pod=""
      for _ in $(seq 1 15); do
        pod="$(select_target_pod "$target" 2>/dev/null || true)"
        [[ -n "$pod" ]] && break
        sleep 1
      done
      local inject_ts
      inject_ts="$(python3 -c 'import time; print(f"{time.time():.3f}")')"
      if [[ -n "$pod" ]]; then
        log "Fault $((idx + 1))/${count} (+${off}s): restart ${target} (pod ${pod})"
        kubectl -n "$NS" delete pod "$pod" --wait=false >/dev/null
        printf '{"index":%d,"offset_s":%s,"inject_ts":%s,"action":"restart","target":"%s","pod":"%s"}\n' \
          "$((idx + 1))" "$off" "$inject_ts" "$target" "$pod" >> "$events_jsonl"
      else
        log "WARNING: no ready pod found for ${target} at +${off}s"
      fi
      idx=$((idx + 1))
    done
  elif [[ "$series" == "pause" && "$count" -gt 0 ]]; then
    local idx=0
    for off in $offsets; do
      local target_epoch
      target_epoch="$(python3 -c 'import sys; print(f"{float(sys.argv[1]) + float(sys.argv[2]):.3f}")' "$start_epoch" "$off")"
      sleep_until_epoch "$target_epoch"
      local scale_ts zero_ts restore_ts ready_ts
      scale_ts="$(python3 -c 'import time; print(f"{time.time():.3f}")')"
      log "Fault $((idx + 1))/${count} (+${off}s): pause book-service (scale 0, hold ${PAUSE_HOLD}s)"
      kubectl -n "$NS" scale deploy/book-service --replicas=0 >/dev/null
      kubectl -n "$NS" wait --for=delete pod -l app=book-service --timeout=60s >/dev/null
      zero_ts="$(python3 -c 'import time; print(f"{time.time():.3f}")')"
      sleep "$PAUSE_HOLD"
      restore_ts="$(python3 -c 'import time; print(f"{time.time():.3f}")')"
      kubectl -n "$NS" scale deploy/book-service --replicas=2 >/dev/null
      kubectl -n "$NS" rollout status deploy/book-service --timeout=120s >/dev/null
      ready_ts="$(python3 -c 'import time; print(f"{time.time():.3f}")')"
      log "Fault $((idx + 1))/${count}: book-service recovered"
      printf '{"index":%d,"offset_s":%s,"action":"pause","target":"book-service","scale_ts":%s,"zero_ts":%s,"restore_ts":%s,"ready_ts":%s}\n' \
        "$((idx + 1))" "$off" "$scale_ts" "$zero_ts" "$restore_ts" "$ready_ts" >> "$events_jsonl"
      idx=$((idx + 1))
    done
  fi

  set +e
  wait "$CURRENT_K6_PID"
  local k6_exit=$?
  set -e
  CURRENT_K6_PID=""

  wait_cluster_clean
  local dlq_after
  dlq_after="$(kubectl -n "$NS" exec rabbitmq-0 -- rabbitmqctl list_queues name messages --quiet | awk '$1 == "cart.book.events.dlq" {print $2}' || echo 0)"
  dlq_after="${dlq_after:-0}"

  postprocess_case "$series" "$count" "$DURATION_SEC" "$start_epoch" "$k6_json" "$log_file" "$events_jsonl" "$out_json" "$k6_exit" "$dlq_after"
  sleep 10
}

reprocess_existing() {
  for path in "${OUT_DIR}"/avail_*.json; do
    local base
    base="$(basename "$path")"
    [[ "$base" == avail_k6_* ]] && continue
    local series count dur start_epoch k6_exit dlq_after
    read -r series count dur start_epoch k6_exit dlq_after < <(python3 -c '
import json, sys
d = json.load(open(sys.argv[1], encoding="utf-8"))
print(d["series"], d["fault_count"], d["duration_sec"], d["measure_start_ts"], d["k6_exit_code"], d["dlq_after"])
' "$path")
    local k6_json="${OUT_DIR}/avail_k6_${series}_k${count}.json"
    local log_file="${OUT_DIR}/avail_${series}_k${count}.log"
    local events_jsonl="${OUT_DIR}/avail_events_${series}_k${count}.jsonl"
    if [[ -f "$k6_json" && -f "$log_file" && -f "$events_jsonl" ]]; then
      postprocess_case "$series" "$count" "$dur" "$start_epoch" "$k6_json" "$log_file" "$events_jsonl" "$path" "$k6_exit" "$dlq_after"
    fi
  done
}

aggregate_csv() {
  python3 - "$OUT_DIR" <<'PY'
import csv, glob, json, os, sys

out_dir = sys.argv[1]
files = sorted(glob.glob(os.path.join(out_dir, "avail_*.json")))
raw = {}
for path in files:
    base = os.path.basename(path)
    if base.startswith("avail_k6_"):
        continue
    d = json.load(open(path, encoding="utf-8"))
    raw[(d["series"], int(d["fault_count"]))] = d

baseline = raw.get(("baseline", 0))
rows = []
for series in ("restart", "pause"):
    series_items = []
    if baseline:
        b = json.loads(json.dumps(baseline))
        b["series"] = series
        series_items.append(b)
    for (s, k), d in sorted(raw.items(), key=lambda x: x[0][1]):
        if s == series and k > 0:
            series_items.append(d)

    total_down = sum(float(it["metrics"]["t_down_s"]) for it in series_items if int(it["fault_count"]) > 0)
    total_k = sum(int(it["fault_count"]) for it in series_items if int(it["fault_count"]) > 0)
    mttr_avg = (total_down / total_k) if total_k > 0 else 0.0

    for item in series_items:
        m = item["metrics"]
        lam_min = float(item["lambda_per_min"])
        lam_sec = lam_min / 60.0
        k_est_linear = max(0.0, 1.0 - lam_sec * mttr_avg)
        rows.append({
            "series": series,
            "fault_count": item["fault_count"],
            "lambda_per_min": item["lambda_per_min"],
            "duration_sec": item["duration_sec"],
            "req_count": m["req_count"],
            "failed_count": m["failed_count"],
            "error_rate_pct": m["error_rate_pct"],
            "k_req": m["k_req"],
            "t_total_s": m["t_total_s"],
            "t_up_s": m["t_up_s"],
            "t_down_s": m["t_down_s"],
            "k_g": m["k_g"],
            "k_g_probe_only": m["k_g_probe_only"],
            "mtbf_s": m["mtbf_s"] if m["mtbf_s"] is not None else "",
            "mttr_s": m["mttr_s"],
            "k_est_linear": round(k_est_linear, 6),
            "data_errors": m["data_errors"],
            "dropped_iterations": m["dropped_iterations"],
            "dlq_after": item["dlq_after"],
            "latency_avg_ms": m["latency_avg_ms"],
            "latency_p95_ms": m["latency_p95_ms"],
            "latency_p99_ms": m["latency_p99_ms"],
        })

if not rows:
    print("No avail_*.json files found", file=sys.stderr)
    sys.exit(1)

csv_path = os.path.join(out_dir, "availability_summary.csv")
with open(csv_path, "w", newline="", encoding="utf-8") as fh:
    writer = csv.DictWriter(fh, fieldnames=list(rows[0].keys()))
    writer.writeheader()
    writer.writerows(rows)
print(f"Wrote {len(rows)} rows to {csv_path}")
PY
}

if [[ "$REPROCESS_EXISTING" == "1" ]]; then
  reprocess_existing
  aggregate_csv
  exit 0
fi

if [[ "$AGGREGATE_ONLY" == "1" ]]; then
  aggregate_csv
  exit 0
fi

if [[ "$ONLY_SERIES" == "all" || "$ONLY_SERIES" == "baseline" ]]; then
  run_case baseline 0 ""
fi

if [[ "$ONLY_SERIES" == "all" || "$ONLY_SERIES" == "restart" ]]; then
  run_case restart 1 "30"
  run_case restart 2 "20 95"
  run_case restart 4 "12 50 88 126"
  run_case restart 6 "8 33 58 83 108 133"
fi

if [[ "$ONLY_SERIES" == "all" || "$ONLY_SERIES" == "pause" ]]; then
  run_case pause 1 "30"
  run_case pause 2 "15 95"
  run_case pause 3 "10 62 114"
  run_case pause 4 "5 44 83 122"
fi

aggregate_csv
log "Availability experiment completed"
