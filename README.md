# Rased (رصد)

Real-time payment screening for anti-money-laundering (AML). Rased checks every payment **before** it goes through, holds suspicious ones, and gives a human analyst the evidence to decide.

> Status: **week 0, walking skeleton.** The structure, quality gates and local setup are in place. No features yet. See the [roadmap](docs/05-delivery/DEVELOPMENT_ROADMAP.md).

## Repository layout

| Path | What it is |
|---|---|
| [`backend/`](backend/) | Spring Boot + Spring Modulith app (Java 21). One app, seven strict modules: `intake`, `lists`, `screening`, `monitoring`, `cases`, `assistant`, `audit` ([ADR-0001](docs/adr/ADR-0001-modular-monolith.md)) |
| [`ui/`](ui/) | Angular front end for analysts |
| [`docs/`](docs/) | Product, requirements, architecture, engineering, delivery and quality documents; ADRs in [`docs/adr/`](docs/adr/) |
| [`infra/`](infra/) | Files used by local infrastructure (database init script) |
| `docker-compose.yml` | Local dependencies with memory caps and profiles |
| `.github/workflows/ci.yml` | Quality gate on GitHub (runs on every PR) |
| `.gitlab-ci.yml` | The same gate for GitLab, as planned in [CI_CD_STRATEGY](docs/05-delivery/CI_CD_STRATEGY.md) |

## Run it locally

Needs: Java 21, Node 22 (22.22.3 or later), Docker. Everything is free; nothing calls a paid service.

```bash
# 1. Local settings (once). .env is ignored by Git; put your own passwords in it,
#    and an account key: ACCOUNT_ENCRYPTION_KEY=$(openssl rand -base64 32)
cp .env.example .env

# 2. Start PostgreSQL, Elasticsearch, Kafka, Redis, Keycloak and the anomaly model
#    (each with a memory cap; the first start builds the model image and takes a few minutes)
docker compose --profile core up -d --wait

# 3. Start the backend (Flyway creates the schema on startup)
cd backend
set -a; . ../.env; set +a
./mvnw spring-boot:run
# health check: http://localhost:8080/actuator/health

# 4. Start the UI (in another terminal)
cd ui && npm install && npm start      # http://localhost:4200 (English; npm run start:fr for French)
# The UI sends you to the Keycloak login page. Sign in as analyst1, supervisor1 or admin1
# with the RASED_DEMO_PASSWORD from .env. Calls to /api go through the dev server to :8080.
```

### If something doesn't start

- **A port is already taken** (another project's Postgres or Redis): set `POSTGRES_PORT`, `REDIS_PORT`... in `.env`, see the top of `.env.example`.
- **The `anomaly` image can't download Python packages** (seen with Docker inside WSL, whose DNS can fail during builds): `docker build --network host -t rased-anomaly ./ml`, then `docker compose --profile core up -d` again.
- **Every payment is held with `SCREENING_UNAVAILABLE`**: that is fail closed doing its job. Check that `SPRING_PROFILES_ACTIVE=local` is in `.env` (laptop time limits) and that the lists have been downloaded (admin screen).

### Screen a payment

The API contract is [`api/openapi.yaml`](api/openapi.yaml) (open it in any OpenAPI viewer). With the backend running, the lists are downloaded a few seconds after the first start, then every day at 03:00 UTC (an admin can also press "Download now"). Until the first download finishes, every payment is held with `SCREENING_UNAVAILABLE`, which is the fail-closed rule working as designed.

```bash
set -a; . ./.env; set +a
# A payment channel logs in with its client id and secret (OAuth2 client credentials).
TOKEN=$(curl -s http://localhost:8180/realms/rased/protocol/openid-connect/token \
  -d grant_type=client_credentials -d client_id=rased-channel \
  -d "client_secret=$RASED_CHANNEL_SECRET" | jq -r .access_token)

curl -s -X POST http://localhost:8080/api/v1/payments \
  -H "Authorization: Bearer $TOKEN" \
  -H 'Content-Type: application/json' -H 'Idempotency-Key: demo-0000001' \
  -d '{"endToEndId":"E2E-1","channel":"TRANSFER",
       "debtor":{"name":"Mohamed Ben Ali","account":"TN5904018104004942712345","country":"TN"},
       "creditor":{"name":"Acme Trading SARL","account":"AE070331234567890123456","country":"AE"},
       "instructedAmount":{"amount":"4900.000","currency":"TND"}}'
```

Send it again with the same `Idempotency-Key` and you get the same answer; change the amount and keep the key and you get `409`. Without the `Authorization` header you get `401`. Tokens last 5 minutes. Test users and clients are listed in [infra/keycloak/README.md](infra/keycloak/README.md).

## Checks you can run before pushing

The pipeline runs exactly these, so if they pass on your machine they pass in CI.

```bash
# Backend: format check, style check, unit + architecture tests, integration tests
cd backend && ./mvnw verify
./mvnw spotless:apply        # fixes formatting for you

# UI
cd ui && npm run format:check && npm run lint && npm run test:ci && npm run build
npm run format               # fixes formatting for you
```

## How we work

Branch per issue, pull request per branch, conventional-commit titles (`feat(screening): ...`), merge only on a green pipeline, and the [Definition of Done](docs/06-quality/DEFINITION_OF_DONE.md) checklist in every PR. Details: [GIT_WORKFLOW](docs/05-delivery/GIT_WORKFLOW.md).
