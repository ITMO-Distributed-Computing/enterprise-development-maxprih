#!/bin/bash
set -euo pipefail

cat > /home/postgres/patroni.yml <<EOF
bootstrap:
  method: initdb
  post_bootstrap: /home/postgres/bootstrap.sh
  dcs:
    ttl: 30
    loop_wait: 10
    retry_timeout: 10
    maximum_lag_on_failover: 1048576
    synchronous_mode: true
    synchronous_mode_strict: false
    postgresql:
      use_pg_rewind: true
      parameters:
        max_connections: 100
        shared_buffers: 64MB
        checkpoint_timeout: 30s
        checkpoint_completion_target: 0.1
  pg_hba:
    - local all all trust
    - host all all 0.0.0.0/0 md5
    - host replication ${PATRONI_REPLICATION_USERNAME} 0.0.0.0/0 md5
  initdb:
    - auth-host: md5
    - auth-local: trust
    - encoding: UTF8
    - locale: en_US.UTF-8
    - data-checksums
restapi:
  connect_address: '${PATRONI_KUBERNETES_POD_IP}:8008'
kubernetes:
  ports:
    - name: postgres
      port: 5432
postgresql:
  connect_address: '${PATRONI_KUBERNETES_POD_IP}:5432'
  authentication:
    superuser:
      password: '${PATRONI_SUPERUSER_PASSWORD}'
    replication:
      password: '${PATRONI_REPLICATION_PASSWORD}'
EOF

unset PATRONI_SUPERUSER_PASSWORD PATRONI_REPLICATION_PASSWORD
exec patroni /home/postgres/patroni.yml
