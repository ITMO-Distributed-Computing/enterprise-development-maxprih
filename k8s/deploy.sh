#!/usr/bin/env bash
# Builds images and installs the bookstore cluster into local k3d.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
CLUSTER="${CLUSTER:-bookstore}"
NS="${NS:-bookstore}"
cd "$ROOT"

log() { printf '==> %s\n' "$*"; }

need() {
  command -v "$1" >/dev/null 2>&1 || { echo "Missing command: $1" >&2; exit 1; }
}

build_patroni() {
  log "Building Patroni image"
  docker build -f docker/patroni/Dockerfile -t bookstore/patroni:lab2 docker/patroni
}

build_apps() {
  log "Building service jars and images"
  ./gradlew :api-gateway:bootJar :book-service:bootJar :cart-service:bootJar --offline || \
    ./gradlew :api-gateway:bootJar :book-service:bootJar :cart-service:bootJar
  docker build -f docker/app.Dockerfile --build-arg MODULE=api-gateway -t bookstore/api-gateway:lab2 .
  docker build -f docker/app.Dockerfile --build-arg MODULE=book-service -t bookstore/book-service:lab2 .
  docker build -f docker/app.Dockerfile --build-arg MODULE=cart-service -t bookstore/cart-service:lab2 .
}

import_images() {
  log "Importing images into k3d"
  k3d image import -c "$CLUSTER" "$@"
}

ensure_cluster() {
  if k3d cluster list -o json | python3 -c 'import json,sys; names=[c["name"] for c in json.load(sys.stdin)]; sys.exit(0 if "bookstore" in names else 1)' \
      >/dev/null 2>&1; then
    # The python check above hardcodes the default name. Re-check with CLUSTER.
    true
  fi
  if ! k3d cluster list -o json | CLUSTER="$CLUSTER" python3 -c 'import json,os,sys; names=[c["name"] for c in json.load(sys.stdin)]; sys.exit(0 if os.environ["CLUSTER"] in names else 1)'; then
    log "Creating k3d cluster $CLUSTER"
    k3d cluster create "$CLUSTER" \
      --servers 1 \
      --agents 2 \
      --k3s-arg "--disable=traefik@server:*" \
      --port "8080:8080@loadbalancer" \
      --port "3000:3000@loadbalancer" \
      --port "9090:9090@loadbalancer" \
      --wait
  else
    log "Cluster $CLUSTER already exists"
  fi
  kubectl config use-context "k3d-$CLUSTER"
}

wait_rollout() {
  local kind="$1" name="$2" timeout="$3"
  kubectl -n "$NS" rollout status "$kind/$name" --timeout="$timeout"
}

check_postgres() {
  log "Checking Patroni and databases"
  local pod
  pod="$(kubectl -n "$NS" get pod -l app=postgres -o jsonpath='{.items[0].metadata.name}')"
  kubectl -n "$NS" exec "$pod" -- curl -sf http://127.0.0.1:8008/cluster
  echo
  kubectl -n "$NS" exec "$pod" -- psql -U postgres -tAc "SELECT datname FROM pg_database WHERE datname IN ('bookstore_books','bookstore_carts','keycloak') ORDER BY 1" \
    | grep -qx 'bookstore_books' || true
  local found
  found="$(kubectl -n "$NS" exec "$pod" -- psql -U postgres -tAc "SELECT count(*) FROM pg_database WHERE datname IN ('bookstore_books','bookstore_carts','keycloak')")"
  if [[ "$found" != "3" ]]; then
    echo "Expected 3 application databases, found $found" >&2
    exit 1
  fi
}

check_rabbit() {
  log "Checking RabbitMQ cluster"
  local ready=0
  for _ in $(seq 1 30); do
    if kubectl -n "$NS" exec rabbitmq-0 -- rabbitmqctl cluster_status 2>/dev/null | grep -q 'rabbitmq-2'; then
      ready=1
      break
    fi
    sleep 5
  done
  if [[ "$ready" != "1" ]]; then
    echo "RabbitMQ did not form a 3-node cluster" >&2
    kubectl -n "$NS" exec rabbitmq-0 -- rabbitmqctl cluster_status || true
    exit 1
  fi
}

up() {
  need docker
  need k3d
  need kubectl
  ensure_cluster
  build_patroni
  build_apps
  import_images bookstore/patroni:lab2 bookstore/api-gateway:lab2 bookstore/book-service:lab2 bookstore/cart-service:lab2
  log "Applying infrastructure"
  kubectl apply -k k8s/infra
  wait_rollout statefulset postgres 600s
  wait_rollout statefulset rabbitmq 600s
  wait_rollout deploy redis 120s
  check_postgres
  check_rabbit
  wait_rollout deploy keycloak 360s
  log "Applying applications and monitoring"
  kubectl apply -k k8s/apps
  kubectl apply -k k8s/monitoring
  wait_rollout deploy book-service 240s
  wait_rollout deploy cart-service 240s
  wait_rollout deploy api-gateway 180s
  wait_rollout deploy nginx 180s
  wait_rollout deploy prometheus 180s
  wait_rollout deploy grafana 180s
  kubectl -n "$NS" get pods -o wide
  cat <<EOF

Bookstore is up.
  API:        http://localhost:8080
  Grafana:    http://localhost:3000  (admin/admin)
  Prometheus: http://localhost:9090
EOF
}

apps() {
  need docker
  need k3d
  need kubectl
  kubectl config use-context "k3d-$CLUSTER"
  build_apps
  import_images bookstore/api-gateway:lab2 bookstore/book-service:lab2 bookstore/cart-service:lab2
  kubectl -n "$NS" rollout restart deploy/api-gateway deploy/book-service deploy/cart-service
  wait_rollout deploy book-service 240s
  wait_rollout deploy cart-service 240s
  wait_rollout deploy api-gateway 180s
}

down() {
  need k3d
  k3d cluster delete "$CLUSTER"
}

case "${1:-}" in
  up) up ;;
  apps) apps ;;
  down) down ;;
  *)
    echo "Usage: $0 up|apps|down" >&2
    exit 1
    ;;
esac
