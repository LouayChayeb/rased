#!/usr/bin/env bash
# Backup of the Rased database (T-6.5, R-18, NFR-REL-03).
#
#   infra/postgres/backup.sh [folder]      default folder: backups/ (git-ignored)
#
# Writes rased-<UTC time>.dump (pg_dump custom format, compressed, with CREATE DATABASE and its
# grants) and a .sha256 next to it, then reads the file back to be sure it can be restored.
# Only PostgreSQL needs a backup: Elasticsearch and Redis are rebuilt from it (DATA_MODEL.md).
# Full account numbers are encrypted by the app, so the dump holds only their ciphertext; keep
# ACCOUNT_ENCRYPTION_KEY separately, or those numbers can't be read after a restore.
set -euo pipefail
cd "$(dirname "$0")/../.."

folder=${1:-backups}
mkdir -p "$folder"
file="$folder/rased-$(date -u +%Y%m%dT%H%M%SZ).dump"

docker compose exec -T postgres pg_dump -U postgres -d rased --format=custom --compress=6 --create > "$file"
# The dump is only good if pg_restore can read its table of contents.
docker compose exec -T postgres pg_restore --list < "$file" > /dev/null
(cd "$folder" && sha256sum "$(basename "$file")" > "$(basename "$file").sha256")

echo "$file ($(du -h "$file" | cut -f1))"
