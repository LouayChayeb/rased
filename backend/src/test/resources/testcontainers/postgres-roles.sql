-- Runs once when the test PostgreSQL container starts, before Flyway. Creates the app role so the
-- migrations apply the same grants as in docker-compose (infra/postgres/init/01-roles.sh), and the
-- audit tests can check what that role is allowed to do (AC-US-24.2).
create role rased_app nologin;
