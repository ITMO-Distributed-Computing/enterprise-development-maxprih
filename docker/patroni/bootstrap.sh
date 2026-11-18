#!/bin/bash
set -euo pipefail
psql "$1" -v ON_ERROR_STOP=1 -f /home/postgres/bootstrap.sql
