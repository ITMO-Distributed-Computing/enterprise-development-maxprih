#!/usr/bin/env bash
# Injects one failure at a time and waits until the component is healthy again.
set -euo pipefail

NS="${NS:-bookstore}"
KIND="restart"
TARGET=""
DURATION=60
COUNT=1
INTERVAL=60
TIMEOUT=300
DRY_RUN=0
STATE="${STATE:-tests/faults/.state}"
COMMAND="run"
RESTORED=0

usage() {
  cat <<'EOF'
Usage: failures.sh --target <name> [--kind restart|pause] [options]
       failures.sh status
       failures.sh --restore <state-file>

Restart targets: gateway, book-service, cart-service, postgres-primary,
                 postgres-replica, rabbitmq, redis, keycloak
Pause targets:   book-service, cart-service, rabbitmq

--duration   seconds to keep a paused component at zero replicas (default 60)
--count      how many times to repeat the failure (default 1)
--interval   seconds to wait between repetitions (default 60)
--timeout    seconds to wait for recovery (default 300)
--dry-run    print the selected pod or scale target and exit
EOF
}

log() { printf '==> %s\n' "$*"; }

while [[ $# -gt 0 ]]; do
  case "$1" in
    --target) TARGET="$2"; shift 2 ;;
    --kind) KIND="$2"; shift 2 ;;
    --duration) DURATION="$2"; shift 2 ;;
    --count) COUNT="$2"; shift 2 ;;
    --interval) INTERVAL="$2"; shift 2 ;;
    --timeout) TIMEOUT="$2"; shift 2 ;;
    --state) STATE="$2"; shift 2 ;;
    --dry-run) DRY_RUN=1; shift ;;
    --restore) COMMAND="restore"; STATE="$2"; shift 2 ;;
    status) COMMAND="status"; shift ;;
    -h|--help) usage; exit 0 ;;
    *) echo "Unknown argument: $1" >&2; usage; exit 1 ;;
  esac
done

ready_pod() {
  local selector="$1"
  kubectl -n "$NS" get pods -l "$selector" -o json | python3 -c '
import json, sys
pods = json.load(sys.stdin).get("items", [])
for pod in pods:
    ready = any(c.get("type") == "Ready" and c.get("status") == "True" for c in pod.get("status", {}).get("conditions", []))
    if ready:
        print(pod["metadata"]["name"])
        break
'
}

patroni_json() {
  local pod
  pod="$(ready_pod app=postgres)"
  if [[ -z "$pod" ]]; then
    return 1
  fi
  kubectl -n "$NS" exec "$pod" -- curl -sf http://127.0.0.1:8008/cluster
}

leader_name() {
  patroni_json | python3 -c 'import json,sys; members=json.load(sys.stdin)["members"]; print(next(m["name"] for m in members if m["role"]=="leader"))'
}

postgres_pod() {
  local role="$1"
  local pod
  pod="$(ready_pod "app=postgres,role=${role}")"
  if [[ -z "$pod" && "$role" == "primary" ]]; then
    pod="$(ready_pod app=postgres,role=master)"
  fi
  if [[ -z "$pod" ]]; then
    echo "No ready PostgreSQL pod with role ${role}" >&2
    return 1
  fi
  printf '%s\n' "$pod"
}

workload_pod() {
  local selector="$1"
  local pod
  pod="$(ready_pod "$selector")"
  if [[ -z "$pod" ]]; then
    echo "No ready pod for ${selector}" >&2
    return 1
  fi
  printf '%s\n' "$pod"
}

scale_kind() {
  case "$1" in
    rabbitmq) echo statefulset ;;
    *) echo deployment ;;
  esac
}

scale_name() {
  case "$1" in
    gateway) echo api-gateway ;;
    *) echo "$1" ;;
  esac
}

current_replicas() {
  local kind name
  kind="$(scale_kind "$1")"
  name="$(scale_name "$1")"
  kubectl -n "$NS" get "$kind" "$name" -o jsonpath='{.spec.replicas}'
}

write_state() {
  mkdir -p "$(dirname "$STATE")"
  cat > "$STATE" <<EOF
target=$1
kind=$2
replicas=$3
EOF
}

restore_from() {
  local file="$1"
  # shellcheck disable=SC1090
  source "$file"
  if [[ "${kind:-}" == "pause" ]]; then
    local scale_target kind_name
    kind_name="$(scale_kind "$target")"
    scale_target="$(scale_name "$target")"
    log "Restoring ${kind_name}/${scale_target} to ${replicas} replicas"
    kubectl -n "$NS" scale "$kind_name" "$scale_target" --replicas="$replicas"
    kubectl -n "$NS" rollout status "$kind_name/$scale_target" --timeout="${TIMEOUT}s"
  fi
  RESTORED=1
}

on_exit() {
  local status=$?
  if [[ "$RESTORED" != "1" && -f "$STATE" && "$DRY_RUN" != "1" ]]; then
    restore_from "$STATE" || true
  fi
  exit "$status"
}

queue_messages() {
  local queue="$1"
  kubectl -n "$NS" exec rabbitmq-0 -- rabbitmqctl list_queues name messages --quiet \
    | awk -v queue="$queue" '$1 == queue { print $2 }'
}

dlq_messages() {
  queue_messages cart.book.events.dlq
}

unpublished_events() {
  local pod
  pod="$(postgres_pod primary)"
  kubectl -n "$NS" exec "$pod" -- psql -U postgres -d bookstore_books -tAc \
    "SELECT count(*) FROM outbox_events WHERE published_at IS NULL"
}

verify_patroni() {
  local body leaders running sync
  body="$(patroni_json)"
  printf '%s\n' "$body"
  read -r leaders running sync < <(printf '%s' "$body" | python3 -c '
import json, sys
members = json.load(sys.stdin)["members"]
leaders = sum(1 for m in members if m.get("role") == "leader")
running = sum(1 for m in members if m.get("state") in ("running", "streaming"))
sync = sum(1 for m in members if m.get("role") == "sync_standby")
print(leaders, running, sync)
')
  [[ "$leaders" == "1" && "$running" == "3" && "$sync" -ge 1 ]]
}

verify_rabbit() {
  local status
  status="$(kubectl -n "$NS" exec rabbitmq-0 -- rabbitmqctl cluster_status)"
  printf '%s\n' "$status"
  local nodes=0
  for node in rabbitmq-0 rabbitmq-1 rabbitmq-2; do
    if grep -q "$node" <<<"$status"; then
      nodes=$((nodes + 1))
    fi
  done
  [[ "$nodes" == "3" ]]
  local members
  members="$(kubectl -n "$NS" exec rabbitmq-0 -- rabbitmqctl list_queues name type members --quiet | awk '$1 == "cart.book.events"')"
  log "quorum queue: ${members:-missing}"
  local member_count
  member_count="$(grep -o 'rabbit@' <<<"$members" | wc -l | tr -d ' ')"
  [[ "$member_count" == "3" ]]
}

wait_drained() {
  local deadline=$((SECONDS + TIMEOUT))
  while (( SECONDS < deadline )); do
    local unpublished="" queued=""
    unpublished="$(unpublished_events || true)"
    queued="$(queue_messages cart.book.events || true)"
    unpublished="${unpublished//[[:space:]]/}"
    if [[ "$unpublished" == "0" && "$queued" == "0" ]]; then
      log "Outbox and book queue are empty"
      return 0
    fi
    log "Waiting for drain: unpublished=${unpublished:-?} queue=${queued:-?}"
    sleep 5
  done
  return 1
}

verify_recovered() {
  log "Waiting for workloads"
  kubectl -n "$NS" rollout status statefulset/postgres --timeout="${TIMEOUT}s"
  kubectl -n "$NS" rollout status statefulset/rabbitmq --timeout="${TIMEOUT}s"
  kubectl -n "$NS" rollout status deploy/redis --timeout="${TIMEOUT}s"
  kubectl -n "$NS" rollout status deploy/keycloak --timeout="${TIMEOUT}s"
  kubectl -n "$NS" rollout status deploy/book-service --timeout="${TIMEOUT}s"
  kubectl -n "$NS" rollout status deploy/cart-service --timeout="${TIMEOUT}s"
  kubectl -n "$NS" rollout status deploy/api-gateway --timeout="${TIMEOUT}s"
  kubectl -n "$NS" rollout status deploy/nginx --timeout="${TIMEOUT}s"
  verify_patroni
  verify_rabbit
  wait_drained
  local dlq
  dlq="$(dlq_messages)"
  log "DLQ messages before=${DLQ_BEFORE:-?} after=${dlq}"
  [[ -n "$dlq" && "$dlq" -le "${DLQ_BEFORE:-0}" ]]
}

select_pod() {
  case "$TARGET" in
    gateway) workload_pod app=api-gateway ;;
    book-service) workload_pod app=book-service ;;
    cart-service) workload_pod app=cart-service ;;
    postgres-primary) postgres_pod primary ;;
    postgres-replica) postgres_pod replica ;;
    rabbitmq) workload_pod app=rabbitmq ;;
    redis) workload_pod app=redis ;;
    keycloak) workload_pod app=keycloak ;;
    *) echo "Unsupported target: $TARGET" >&2; return 1 ;;
  esac
}

run_restart() {
  local pod leader=""
  pod="$(select_pod)"
  if [[ "$TARGET" == "postgres-primary" ]]; then
    leader="$(leader_name)"
    log "Current primary is ${leader}"
  fi
  if [[ "$DRY_RUN" == "1" ]]; then
    log "Dry run: would delete pod ${pod}"
    return 0
  fi
  DLQ_BEFORE="$(dlq_messages || echo 0)"
  log "Deleting pod ${pod}"
  kubectl -n "$NS" delete pod "$pod" --wait=false
  verify_recovered
  if [[ "$TARGET" == "postgres-primary" ]]; then
    local now
    now="$(leader_name)"
    log "Primary after recovery is ${now}"
    if [[ "$now" == "$leader" ]]; then
      echo "Primary did not change" >&2
      return 1
    fi
  fi
}

run_pause() {
  case "$TARGET" in
    book-service|cart-service|rabbitmq) ;;
    *) echo "Pause is supported for book-service, cart-service and rabbitmq" >&2; return 1 ;;
  esac
  local replicas kind_name name
  replicas="$(current_replicas "$TARGET")"
  kind_name="$(scale_kind "$TARGET")"
  name="$(scale_name "$TARGET")"
  if [[ "$DRY_RUN" == "1" ]]; then
    log "Dry run: would scale ${kind_name}/${name} from ${replicas} to 0 for ${DURATION}s"
    return 0
  fi
  DLQ_BEFORE="$(dlq_messages || echo 0)"
  write_state "$TARGET" pause "$replicas"
  log "Scaling ${kind_name}/${name} to 0"
  kubectl -n "$NS" scale "$kind_name" "$name" --replicas=0
  kubectl -n "$NS" wait --for=delete pod -l "app=${name}" --timeout="${TIMEOUT}s"
  log "Holding for ${DURATION}s"
  sleep "$DURATION"
  log "Restoring ${kind_name}/${name} to ${replicas}"
  kubectl -n "$NS" scale "$kind_name" "$name" --replicas="$replicas"
  RESTORED=1
  rm -f "$STATE"
  verify_recovered
}

show_status() {
  kubectl -n "$NS" get pods -o wide
  echo
  patroni_json || true
  echo
  kubectl -n "$NS" exec rabbitmq-0 -- rabbitmqctl cluster_status || true
}

if [[ "$COMMAND" == "status" ]]; then
  show_status
  exit 0
fi

if [[ "$COMMAND" == "restore" ]]; then
  restore_from "$STATE"
  verify_recovered
  rm -f "$STATE"
  exit 0
fi

if [[ -z "$TARGET" ]]; then
  usage
  exit 1
fi

trap on_exit EXIT

for ((i = 1; i <= COUNT; i++)); do
  log "Failure ${i}/${COUNT}: ${KIND} ${TARGET}"
  if [[ "$KIND" == "restart" ]]; then
    run_restart
  elif [[ "$KIND" == "pause" ]]; then
    run_pause
  else
    echo "Unknown kind: $KIND" >&2
    exit 1
  fi
  if (( i < COUNT )); then
    log "Waiting ${INTERVAL}s"
    sleep "$INTERVAL"
  fi
done

log "Failure scenario completed"
