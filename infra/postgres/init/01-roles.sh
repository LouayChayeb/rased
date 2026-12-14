#!/bin/bash
# Runs once, the first time the PostgreSQL volume is created.
# Creates two users (docs/04-engineering/SECURITY_DESIGN.md, least privilege):
#   rased_migrate : owns the schema; Flyway uses it to create and change tables.
#   rased_app     : what the running app uses; it can read and write rows, not change tables.
# To run it again: docker compose --profile core down -v  (this deletes local data).
set -euo pipefail

psql -v ON_ERROR_STOP=1 \
  -v app_pw="$DB_PASSWORD_APP" -v migrate_pw="$DB_PASSWORD_MIGRATE" \
  --username "$POSTGRES_USER" --dbname "$POSTGRES_DB" <<'SQL'
create role rased_migrate login password :'migrate_pw';
create role rased_app login password :'app_pw';

grant connect on database rased to rased_app, rased_migrate;
grant usage, create on schema public to rased_migrate;
grant usage on schema public to rased_app;

-- Tables that rased_migrate creates later are automatically readable/writable by rased_app.
alter default privileges for role rased_migrate in schema public
  grant select, insert, update, delete on tables to rased_app;
alter default privileges for role rased_migrate in schema public
  grant usage, select on sequences to rased_app;

-- Extensions need a superuser, so create pgvector here; Flyway's V1 then finds it present.
create extension if not exists vector;
SQL
