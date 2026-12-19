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
| `REDIS_URL` | `redis://localhost:6379` | no | Live counters for the behaviour rules (US-18). Without Redis every payment is held with `SCREENING_UNAVAILABLE` |
| `REDIS_TIMEOUT` | `100ms` | no | A slower answer holds the payment (fail closed) |
| `MONITORING_RULES` | `rules-v1` | no | Which `monitoring/rules-vN.yaml` the behaviour rules use; stored with each decision |
| `ANOMALY_ENABLED` | `true` | no | Ask the anomaly model (US-19). On because the evaluation report (`ml/reports/evaluation.md`) shows it adds catches (AC-US-19.2). Needs the `anomaly` service; `false` in integration tests, e2e and the Azure demo |
| `ANOMALY_URL` | `http://localhost:8090` | no | The `anomaly` service from `ml/` |
| `ANOMALY_TIMEOUT` | `50ms` | no | A slower answer holds the payment (fail closed) |
| `ANOMALY_HOLD_AT` | `0.99` | no | A score at or above this holds the payment with `ANOMALY` |
| `ES_JAVA_OPTS` | `-Xms512m -Xmx1g` | no | Memory cap |
| `KAFKA_BOOTSTRAP` | `localhost:9092` | no | KRaft single node; `kafka:9092` inside Compose |
| `KAFKA_LISTENER_ENABLED` | `true` | no | `false` to run without Kafka (REST only) |
| `OUTBOX_RELAY_ENABLED` | `true` | no | `false` keeps decision events in the outbox table |
| `REDIS_URL` | `redis://redis:6379` | no | |
| `OIDC_ISSUER_URI` | `http://localhost:8180/realms/rased` | no | Entra ID URL in demo. Tokens from another issuer get 401 |
| `OIDC_AUDIENCE` | `rased-api` | no | Tokens must name this API as audience |
| `KEYCLOAK_ADMIN_PASSWORD` | *** | **yes** | Keycloak admin console (`admin`), http://localhost:8180 |
| `RASED_DEMO_PASSWORD` | *** | **yes** | Password of all local test users (`analyst1`, `supervisor1`, `admin1`...) |
| `RASED_CHANNEL_SECRET` | *** | **yes** | Client secret of `rased-channel` (payment channel) |
| `ACCOUNT_ENCRYPTION_KEY` | *** | **yes** | 32 random bytes, Base64 (`openssl rand -base64 32`). Encrypts full account numbers; no default, the backend refuses to start without it. Keep it with the database backups: without it the full numbers can't be read |
| `OIDC_CLIENT_SECRET` | *** | **yes** | Confidential clients only |
| `ANOMALY_URL` | `http://anomaly-svc:8000` | no | |
| `ANOMALY_TIMEOUT_MS` | `50` | no | |
| `ES_TIMEOUT_MS` / `REDIS_TIMEOUT_MS` | `100` / `20` | no | Fail-closed budget |
| `ASSISTANT_PROVIDER` | `ollama` | no | Main chat model: `ollama` or `gemini` (ADR-0004) |
| `ASSISTANT_FALLBACK` | `gemini` | no | Asked only when the main model can't answer: `gemini`, `ollama` or `none`. Gemini without a key counts as `none` |
| `ASSISTANT_TIMEOUT` | `120s` | no | Longest wait for one answer (a small model on a laptop CPU is slow) |
| `ASSISTANT_EMBEDDING_PROVIDER` | `ollama` | no | Model that turns text into vectors. No fallback: vectors from two models can't be mixed |
| `ASSISTANT_CORPUS_LOAD` | `true` | no | Load `corpus/` into pgvector 20 s after start and every 10 minutes (unchanged documents skipped). `false` in integration tests |
| `OLLAMA_URL` | `http://localhost:11434` | no | `docker compose --profile ai up -d ollama`, or Ollama installed on the machine |
| `OLLAMA_CHAT_MODEL` / `OLLAMA_EMBEDDING_MODEL` | `llama3.1:8b` / `nomic-embed-text` | no | `ollama pull` both once (about 5 GB and 0.3 GB; Ollama needs about 5 GB of free RAM) |
| `OLLAMA_CHAT_DIGEST` | first characters of the digest from `ollama list` | no | Pins the model build: another build under the same name is refused. Empty = not pinned |
| `GEMINI_API_KEY` | *** | **yes** | From Google AI Studio. Free tier only, billing never enabled. Empty = Gemini not used |
| `GEMINI_CHAT_MODEL` / `GEMINI_EMBEDDING_MODEL` | `gemini-2.5-flash` / `gemini-embedding-001` | no | Check the free-tier models and limits in AI Studio; they change |
| `ASSISTANT_RATE_PER_MIN` / `ASSISTANT_TOKENS_PER_DAY` | `10` / `50000` | no | Per-user limits (LLM10, FR-AST-06): questions per minute (bursts up to this, refilled evenly) and model tokens per UTC day. Beyond either: `429` with `Retry-After`. Redis down: the assistant answers `503` (fail closed on cost) |
| `LIST_OFAC_URL` / `LIST_UN_URL` | official URLs | no | Check current URLs and terms before use |
| `LIST_REFRESH_CRON` | `0 0 3 * * *` | no | 03:00 UTC daily |
| `SCREENING_SEARCH_TIMEOUT` | `100ms` | no | Longest wait for one candidate search; slower means Hold (US-11). Tests use 3 s |
| `AUDIT_VERIFY_CRON` | `0 30 2 * * *` | no | Nightly audit chain check, 02:30 UTC |
| `AUDIT_VERIFY_ENABLED` | `true` | no | `false` turns the nightly check off (tests) |
| `CASES_HIGH_RISK_THRESHOLD` | `0.85` | no | A clear at or above this risk needs a second person's approval (US-15). Escalations always do |
| `RESCREEN_WINDOW` | `90d` | no | After a list update, counterparties seen in this window are re-screened against the new names (US-03) |
| `RETENTION_CLOSED_CASE_DAYS` | `90` | no | ADR-0005 |
| `OTEL_EXPORTER_OTLP_ENDPOINT` | `http://otel-collector:4317` | no | |
| `TZ` | `UTC` | no | All containers in UTC |

## Versioned configuration files (in Git)

| File | Contents | Version recorded in |
|---|---|---|
| `rules/rules-vN.yaml` | Velocity limits, structuring threshold and window, high-risk country list | `screening_decision.rule_version` |
| `backend/src/main/resources/screening/thresholds.yaml` | Match threshold, matcher weights | `rule_version` (same bundle, recommendation) |
| `ml/models/anomaly-x.y.z/` | Model file + metadata | `model_version` |
| `corpus/` | RAG documents | `rag_document.version_checksum` |
| `eval/rag/golden.jsonl` | 50 golden questions | Eval results |
| `backend/src/test/resources/screening/labelled-pairs.csv` (generated by `LabelledSetGenerator`) | ≥ 1,000 name pairs | Accuracy results |

## Local resource limits
See [TECH_STACK](../03-architecture/TECH_STACK.md#resource-budget-on-a-16-gb-laptop-recommendation).
