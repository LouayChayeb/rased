#!/usr/bin/env bash
# Restore of the Rased database from backup.sh's file (T-6.5, TC-40).
#
#   infra/postgres/restore.sh backups/rased-<time>.dump --yes
#
# REPLACES the current `rased` database: it is dropped (open connections are closed) and created
# again from the file. Stop the backend first. Needs the compose `postgres` service running; on a
# new volume the init script has already created the rased_app and rased_migrate users.
# Afterwards, check it: java -jar backend/target/rased-backend-*.jar verify-audit
set -euo pipefail
cd "$(dirname "$0")/../.."

file=${1:?usage: restore.sh <file.dump> --yes}
[ "${2:-}" = "--yes" ] || { echo "This replaces the rased database. Add --yes to go ahead."; exit 2; }

(cd "$(dirname "$file")" && sha256sum -c "$(basename "$file").sha256")

docker compose exec -T postgres psql -U postgres -d postgres -v ON_ERROR_STOP=1 -q \
  -c "drop database if exists rased with (force)"
# --create: the database is created from the file, with its own grants (CONNECT for the app users).
docker compose exec -T postgres pg_restore -U postgres -d postgres --create --exit-on-error < "$file"

echo "restored $file"
