<p align="center">
  <img src="docs/assets/banner.svg" alt="Rased: real-time AML payment screening" width="100%">
</p>

<p align="center">
  <a href="https://github.com/louaychayeb/rased/actions/workflows/ci.yml"><img src="https://github.com/louaychayeb/rased/actions/workflows/ci.yml/badge.svg?branch=main" alt="ci"></a>
  <a href="https://github.com/louaychayeb/rased/actions/workflows/e2e.yml"><img src="https://github.com/louaychayeb/rased/actions/workflows/e2e.yml/badge.svg?branch=main" alt="e2e"></a>
  <a href="https://github.com/louaychayeb/rased/actions/workflows/security.yml"><img src="https://github.com/louaychayeb/rased/actions/workflows/security.yml/badge.svg?branch=main" alt="security"></a>
  <a href="https://github.com/louaychayeb/rased/actions/workflows/rag-eval.yml"><img src="https://github.com/louaychayeb/rased/actions/workflows/rag-eval.yml/badge.svg?branch=main" alt="rag-eval"></a>
  <img src="https://img.shields.io/badge/Java-21-3987E8?style=flat-square" alt="Java 21">
  <img src="https://img.shields.io/badge/Spring%20Boot-4.2-35B779?style=flat-square" alt="Spring Boot 4.2">
  <img src="https://img.shields.io/badge/Angular-22-EF5350?style=flat-square" alt="Angular 22">
  <img src="https://img.shields.io/badge/cost-%240-20B89A?style=flat-square" alt="Runs for $0">
</p>

<p align="center">
  <a href="#see-it">See it</a> ·
  <a href="#results">Results</a> ·
  <a href="#how-it-works">How it works</a> ·
  <a href="#run-it-locally">Run it</a> ·
  <a href="docs/DEMO_SCRIPT.md">Demo script</a> ·
  <a href="docs/results.md">Full results</a>
</p>

---

**Rased** (رصد, "to watch closely") checks every payment **before** it goes through. It screens the names against the real OFAC and UN sanctions lists, runs behaviour rules and an anomaly model, and holds anything suspicious as a case for a human analyst, with all the evidence on one screen.

| The problem | What Rased does |
|---|---|
| A bank must never send money to a sanctioned person. | Every payment is screened before it is executed, in under **100 ms** at p95 at 100 payments a second. |
| One Arabic name has many Latin spellings, and loose matching floods analysts with false alarms. | Four name matchers combined, rare-word evidence, weak aliases ignored: **98.3%** recall at **83.8%** precision. |
| Months later, an inspector asks why a payment was let through. | Every decision stores the exact list, rule and model versions, is **hash-chained** so edits show, and can be **replayed**. |
| Checks fail: a list is missing, a service is down. | **Fail closed**: if any check can't run, the payment is held, never passed ([ADR-0003](docs/adr/ADR-0003-fail-closed.md)). |
| AI is useful, but must not decide. | A local assistant explains the evidence **with citations** and can only read, never clear a payment. |

> **Status: all six weeks built.** Every number below is measured in CI and reproducible. How, and on what data, is in [docs/results.md](docs/results.md). All customer and payment data is fake; only the sanctions lists are real public data.

## See it

Every screenshot below is taken by CI from the **real running system**: the full stack, the real OFAC and UN lists, the local AI model, and three minutes of payments sent by the load test. Nothing is mocked. The job is [`screenshots.yml`](.github/workflows/screenshots.yml).

### 1. The analyst's day starts here

![Dashboard: today's payments, holds and open cases](docs/screenshots/dashboard.png)

<table>
  <tr>
    <td width="50%"><img src="docs/screenshots/payments.png" alt="Payment monitoring"><br><sub><b>Payment monitoring.</b> Every payment and its decision, live.</sub></td>
    <td width="50%"><img src="docs/screenshots/alerts.png" alt="Alert queue"><br><sub><b>Alert queue.</b> Held payments waiting for an analyst.</sub></td>
  </tr>
</table>

### 2. Investigating a held payment

![Case evidence: the matched list entry compared word by word](docs/screenshots/case-evidence.png)

<table>
  <tr>
    <td width="50%"><img src="docs/screenshots/case-assistant.png" alt="AI assistant with citations"><br><sub><b>AI assistant.</b> Explains the hold and cites each piece of evidence. It can't clear anything.</sub></td>
    <td width="50%"><img src="docs/screenshots/entities.png" alt="Entity explorer"><br><sub><b>Entity explorer.</b> The customer, their accounts, payments and the listed names they touch, as a graph.</sub></td>
  </tr>
</table>

### 3. Four eyes, then proof

<table>
  <tr>
    <td width="50%"><img src="docs/screenshots/approvals.png" alt="Supervisor approvals"><br><sub><b>Approvals.</b> An escalated case needs a second person.</sub></td>
    <td width="50%"><img src="docs/screenshots/audit.png" alt="Audit trail with chain check"><br><sub><b>Audit trail.</b> One click checks the whole hash chain.</sub></td>
  </tr>
  <tr>
    <td width="50%"><img src="docs/screenshots/lists.png" alt="Sanctions lists"><br><sub><b>Sanctions lists.</b> Each OFAC and UN version, checksummed.</sub></td>
    <td width="50%"><img src="docs/screenshots/system.png" alt="System monitoring"><br><sub><b>System health.</b> The status of every dependency.</sub></td>
  </tr>
</table>

<details>
<summary>Sign-in page (Keycloak, three roles: analyst, supervisor, admin)</summary>

![Login](docs/screenshots/login.png)

</details>

A 2-minute walkthrough (held payment → investigation → escalation → approval → audit check → replay) is scripted in [docs/DEMO_SCRIPT.md](docs/DEMO_SCRIPT.md).

## Results

| What | Result | Data |
|---|---|---|
| Name matching | recall **98.3%**, precision **83.8%** at threshold 0.66; CI fails below 98% recall | 1,300 labelled synthetic name pairs |
| Anomaly model on top of the rules | **+21** of 60 injected cases caught, **+1.9** false holds per 1,000 | fake payments, a population the model never saw |
| AI assistant (Ragas) | faithfulness **0.925**, context recall **1.000**, all 3 unanswerable questions refused | 50-question golden set, `llama3.1:8b` |
| Prompt injection | **50 of 50** attacks flagged, **0 of 30** ordinary texts; **0** state changes possible by design | hand-written set in English, French and Arabic |
| Load (100 payments/s, 5 min) | p95 **38 to 93 ms** (target 200), **0.06%** held as unavailable, 0 errors; no payment lost or decided twice ([details](docs/results.md#load-test-us-27-tc-38-tc-30)) | real lists, whole stack on one 4-core GitHub runner |
| Fail closed | **100%** of payments held as unavailable with Elasticsearch stopped, no 5xx | load test `es-down` |
| Mutation testing (PIT) | **85%** of 553 mutants killed in the domain code | nightly `mutation` job |
| Security scans | **0** high or critical findings (Trivy: code, jar, model image); ZAP API scan **0** warnings | every PR touching dependencies |
| Backup and restore drill | every table restored with the same row count, audit chain valid, decision replay identical | monthly CI job |

### How it got fast

The first load runs missed the 200 ms target. Each fix below was measured on its own, before and after, on the same runner and the same real lists.

![p95 latency per optimisation step](docs/assets/speed.svg)

What changed, in order: faster anomaly scoring (10 ms to 0.2 ms per score, same scores); a bigger connection pool, a calmer circuit breaker, outbox batches and a name cache; a name normaliser without per-call regular expressions or a shared lock; and time-ordered ids from per-thread generators, which removed a lock that every request waited on. Backend CPU fell from 45% to 30% of one core. Details: [docs/results.md](docs/results.md#load-test-us-27-tc-38-tc-30).

Read the numbers with [the limits](docs/06-quality/KNOWN_LIMITATIONS.md) in mind.

## How it works

![Architecture: how a payment moves through Rased](docs/assets/architecture.svg)

One Spring Boot app split into seven modules that can only talk through their public API, checked by tests ([ADR-0001](docs/adr/ADR-0001-modular-monolith.md)). Postgres (with pgvector for the assistant), Elasticsearch for list search, Redis for behaviour counters, Kafka through an outbox, Keycloak for login, Angular for the console, a small Python service for the anomaly model and Ollama for the local LLM.

<table>
  <tr>
    <td><b>Stack</b></td>
    <td>Java 21 · Spring Boot 4.2 · Spring Modulith · Angular 22 · PostgreSQL + pgvector · Elasticsearch · Kafka · Redis · Keycloak · Python (FastAPI, scikit-learn) · Ollama</td>
  </tr>
  <tr>
    <td><b>Quality</b></td>
    <td>JUnit + ArchUnit + Testcontainers · jqwik · PIT · Playwright · k6 · Ragas · Trivy · OWASP ZAP · Prometheus, Grafana and Jaeger (OpenTelemetry)</td>
  </tr>
</table>

- C4 diagrams (context, containers, components) and state machines: [ARCHITECTURE_DIAGRAMS](docs/03-architecture/ARCHITECTURE_DIAGRAMS.md)
- Design: [SYSTEM_ARCHITECTURE](docs/03-architecture/SYSTEM_ARCHITECTURE.md), [DATA_MODEL](docs/03-architecture/DATA_MODEL.md), [API](api/openapi.yaml), [data map](docs/data-map.md)
- Security: [SECURITY_DESIGN](docs/04-engineering/SECURITY_DESIGN.md), [ASVS 5.0 checklist](docs/security/asvs-checklist.md)
- Model: [MODEL_CARD](docs/MODEL_CARD.md) and [evaluation](ml/reports/evaluation.md)

### Key decisions

| ADR | Decision |
|---|---|
| [0001](docs/adr/ADR-0001-modular-monolith.md) | Modular monolith, not microservices |
| [0002](docs/adr/ADR-0002-hexagonal-domain.md) | Pure domain code, adapters at the edges |
| [0003](docs/adr/ADR-0003-fail-closed.md) | Fail closed: hold when any check can't run |
| [0004](docs/adr/ADR-0004-llm-provider.md) | Local LLM (Ollama) first, free Gemini tier as fallback |
| [0005](docs/adr/ADR-0005-data-retention.md) | 90-day retention after a case closes |
| [0006](docs/adr/ADR-0006-sanctions-list-sources.md) | Official OFAC and UN files, versioned and checksummed |
| [0007](docs/adr/ADR-0007-name-matching.md) | Several name matchers combined, threshold picked from a measured curve |
| [0008](docs/adr/ADR-0008-intake-idempotency-outbox.md) | Idempotency keys and a transactional outbox |
| [0009](docs/adr/ADR-0009-audit-hash-chain-replay.md) | Hash-chained audit log and decision replay |
| [0010](docs/adr/ADR-0010-rag-pgvector-hybrid.md) | Assistant retrieval: keyword + vector search in Postgres |
| [0011](docs/adr/ADR-0011-anomaly-model-service.md) | Anomaly model as a small Python service |
| [0012](docs/adr/ADR-0012-zero-cost-hosting.md) | Zero-cost hosting |

### Main limits

Fake customer data and a synthetic name test set; OFAC and UN lists only (no PEP, EU or UK lists); one machine for load numbers; no multi-factor login, retention job or Content Security Policy yet. Full list: [KNOWN_LIMITATIONS](docs/06-quality/KNOWN_LIMITATIONS.md).

## Repository layout

| Path | What it is |
|---|---|
| [`backend/`](backend/) | Spring Boot + Spring Modulith app (Java 21). One app, seven strict modules: `intake`, `lists`, `screening`, `monitoring`, `cases`, `assistant`, `audit` ([ADR-0001](docs/adr/ADR-0001-modular-monolith.md)) |
| [`ui/`](ui/) | Angular front end for analysts |
| [`docs/`](docs/) | Product, requirements, architecture, engineering, delivery and quality documents; ADRs in [`docs/adr/`](docs/adr/) |
| [`ml/`](ml/) | Python anomaly model service (FastAPI, scikit-learn) |
| [`corpus/`](corpus/), [`eval/`](eval/) | Policy texts the assistant cites, and its golden-set evaluation |
| [`load/`](load/) | k6 load test |
| [`e2e/`](e2e/) | Playwright end-to-end tests |
| [`infra/`](infra/) | Local infrastructure files (Keycloak realm, observability, backup scripts, Terraform) |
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
