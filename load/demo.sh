#!/usr/bin/env bash
# Background traffic for the demo video (docs/DEMO_SCRIPT.md): about 2 payments a second for 10
# minutes (DURATION=20m for longer), one in ten paying a name from the current sanctions lists,
# so the dashboard moves and new alerts arrive while recording. Needs k6, the stack and the
# backend running, and RASED_CHANNEL_SECRET in .env.
set -euo pipefail
cd "$(dirname "$0")/.."
set -a; . ./.env; set +a

listed=$(docker compose exec -T postgres psql -U postgres -d rased -tA -c "
  select string_agg(primary_name, '|') from (
    select e.primary_name from list_entry e join list_current c on c.list_version_id = e.list_version_id
    where e.entity_type = 'INDIVIDUAL' order by random() limit 20) x")
[ -n "$listed" ] || { echo "No list loaded yet: open Sanctions Lists and press Download now."; exit 1; }

mkdir -p load/out
k6 run -q --no-usage-report -e SCENARIO=demo -e DURATION="${DURATION:-10m}" -e LISTED="$listed" \
  -e BASE_URL="http://localhost:${SERVER_PORT:-8080}" \
  -e TOKEN_URL="http://localhost:${KEYCLOAK_PORT:-8180}/realms/rased/protocol/openid-connect/token" \
  -e CLIENT_SECRET="$RASED_CHANNEL_SECRET" \
  load/payments.js
