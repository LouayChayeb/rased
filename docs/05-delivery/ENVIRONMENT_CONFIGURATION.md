# Environment configuration

## Environments

| Environment | Purpose | Where | Identity | LLM | Data |
|---|---|---|---|---|---|
| `local` | Daily development | Laptop, docker compose | Keycloak | Ollama | Seeded fake data |
| `test` | Automated tests | Testcontainers in CI | Keycloak test realm / mocked JWT | Ollama (eval jobs) or stub (unit) | Generated per test |
| `ci-stack` | Deploy + smoke in pipeline | Self-hosted runner, compose | Keycloak | Ollama | Seeded |
| `demo` (optional) | Recorded live demo | Azure for Students | Entra ID | Gemini free tier | Seeded |

Spring profiles match: `local`, `test`, `ci`, `demo`.

## Configuration rules
- **Twelve-factor style:** configuration comes from environment variables; the same image runs everywhere (recommendation).
- **Secrets never in Git.** Local: `.env` (ignored). CI: masked protected variables. Azure: Key Vault.
- A committed **`.env.example`** lists every variable with a safe placeholder.
- Business configuration that affects decisions (thresholds, rule parameters) is **versioned in Git** (`rules/rules-vN.yaml`, `screening/thresholds.yaml`) and its version is stored in each decision. It is not changed with environment variables, so replay stays exact.

## Variables

| Variable | Example (local) | Secret | Notes |
|---|---|---|---|
| `SPRING_PROFILES_ACTIVE` | `local` | no | |
| `DB_URL` | `jdbc:postgresql://postgres:5432/rased` | no | |
| `DB_USER_APP` / `DB_PASSWORD_APP` | `rased_app` / *** | **yes** | DML only, no UPDATE/DELETE on audit |
| `DB_USER_MIGRATE` / `DB_PASSWORD_MIGRATE` | `rased_migrate` / *** | **yes** | Flyway only |
| `ES_URL` | `http://elasticsearch:9200` | no | |
| `ES_JAVA_OPTS` | `-Xms512m -Xmx1g` | no | Memory cap |
| `KAFKA_BOOTSTRAP` | `kafka:9092` | no | KRaft single node |
| `REDIS_URL` | `redis://redis:6379` | no | |
| `OIDC_ISSUER_URI` | `http://keycloak:8080/realms/rased` | no | Entra ID URL in demo |
| `OIDC_CLIENT_SECRET` | *** | **yes** | Confidential clients only |
| `ANOMALY_URL` | `http://anomaly-svc:8000` | no | |
| `ANOMALY_TIMEOUT_MS` | `50` | no | |
| `ES_TIMEOUT_MS` / `REDIS_TIMEOUT_MS` | `100` / `20` | no | Fail-closed budget |
| `RASED_ASSISTANT_PROVIDER` | `ollama` | no | `ollama` or `gemini` (ADR-0004) |
| `OLLAMA_URL` | `http://ollama:11434` | no | |
| `OLLAMA_CHAT_MODEL` / `OLLAMA_EMBED_MODEL` | pinned names | no | Pin with digest |
| `GEMINI_API_KEY` | *** | **yes** | Free tier only, billing never enabled |
| `ASSISTANT_RATE_PER_MIN` / `ASSISTANT_TOKENS_PER_DAY` | `10` / `50000` | no | LLM10 caps (recommendation) |
| `LIST_OFAC_URL` / `LIST_UN_URL` | official URLs | no | Check current URLs and terms before use |
| `LIST_REFRESH_CRON` | `0 0 3 * * *` | no | 03:00 UTC daily |
| `RETENTION_CLOSED_CASE_DAYS` | `90` | no | ADR-0005 |
| `OTEL_EXPORTER_OTLP_ENDPOINT` | `http://otel-collector:4317` | no | |
| `TZ` | `UTC` | no | All containers in UTC |

## Versioned configuration files (in Git)

| File | Contents | Version recorded in |
|---|---|---|
| `rules/rules-vN.yaml` | Velocity limits, structuring threshold and window, high-risk country list | `screening_decision.rule_version` |
| `screening/thresholds.yaml` | Match threshold, matcher weights, high-risk threshold for four-eyes | `rule_version` (same bundle, recommendation) |
| `ml/models/anomaly-x.y.z/` | Model file + metadata | `model_version` |
| `corpus/` | RAG documents | `rag_document.version_checksum` |
| `eval/rag/golden.jsonl` | 50 golden questions | Eval results |
| `screening/labelled-pairs.csv` | ≥ 1,000 name pairs | Accuracy results |

## Local resource limits
See [TECH_STACK](../03-architecture/TECH_STACK.md#resource-budget-on-a-16-gb-laptop-recommendation).
