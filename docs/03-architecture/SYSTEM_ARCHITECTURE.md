# System architecture

## Summary

Rased is **one Spring Boot application split into seven strictly separated modules** (a *modular monolith*), plus supporting services: PostgreSQL (with pgvector), Kafka, Elasticsearch, Redis, a small Python anomaly-model service, Ollama for the local LLM, Keycloak for login, and Prometheus/Grafana for monitoring. An Angular single-page app is the analyst UI.

Why a modular monolith rather than microservices: one person, one team. Modules give clean boundaries without network failures and ten deployments. Architecture tests prove the boundaries hold, so a module can be split out later. See [ADR-0001](../adr/ADR-0001-modular-monolith.md).

## Architectural principles

| # | Principle | Where it shows | ADR |
|---|---|---|---|
| 1 | **Modules talk only through published interfaces and events.** | Spring Modulith + ArchUnit tests fail the build on violations | ADR-0001 |
| 2 | **Domain in the middle, adapters around it** (hexagonal architecture). Business logic has no Spring or database code. | `domain` packages compile and test without Spring | ADR-0002 |
| 3 | **Fail closed.** No result means Hold. | Decision engine, circuit breakers | ADR-0003 |
| 4 | **Screening is a pure function** of (payment, list version, rule version, model version). | Replay command | ADR-0009 |
| 5 | **Exactly once.** Idempotency key + unique constraints + outbox. | intake, outbox table | ADR-0008 |
| 6 | **Everything is versioned:** lists, rules, models, prompts, schema. | Decision record, Flyway | ADR-0006 |
| 7 | **Humans decide; AI explains.** The assistant has no state-changing tools. | assistant module | ADR-0004, ADR-0010 |
| 8 | **Zero cost.** Everything runs locally; cloud is optional. | docker compose, Terraform | ADR-0012 |

## Modules

| Module | Responsibility | Owns data | Publishes | Consumes |
|---|---|---|---|---|
| `intake` | REST + Kafka entry, validation, idempotency | `payment`, `idempotency_key` | `PaymentReceived` | – |
| `lists` | Download, version, parse, index sanctions lists | `list_version`, `list_entry`, `list_alias` | `ListVersionPublished` | – |
| `screening` | Normalise, match, decide (Pass/Hold), fail closed | `screening_decision`, `decision_evidence` | `PaymentScreened` | `PaymentReceived` (re-screening runs in `cases`, which calls `ScreeningApi.matchNewNames`) |
| `monitoring` | Behaviour rules (Redis counters), anomaly score | `rule_version`, `model_version` | – (called synchronously by screening through its API) | – |
| `cases` | Alerts, actions, four-eyes approvals | `case`, `case_action`, `approval`, `report_draft` | `CaseClosed` | `PaymentScreened` (Hold), `ListVersionPublished` (re-screen) |
| `assistant` | RAG explain + draft report | `rag_document`, `rag_chunk`, `assistant_interaction` | – | read-only queries to cases |
| `audit` | Hash-chained log, verifier, replay | `audit_entry` | – | all domain events |

`shared` holds only value types used everywhere (`Money`, `PartyName`, `ListVersionId`, `CorrelationId`). It has no logic that belongs to one module.

## Runtime view: one payment

```mermaid
sequenceDiagram
  autonumber
  participant CH as Payment channel
  participant IN as intake
  participant SC as screening
  participant ES as Elasticsearch
  participant MO as monitoring
  participant RD as Redis
  participant ML as Anomaly service (Python)
  participant AU as audit
  participant CA as cases
  CH->>IN: POST /payments (Idempotency-Key)
  IN->>IN: validate, store, dedupe
  IN->>SC: screen(payment)
  SC->>SC: normalise names
  SC->>ES: candidate search (list version v)
  ES-->>SC: candidates
  SC->>MO: evaluate(payment)
  MO->>RD: update and read counters
  MO->>ML: score(features)
  ML-->>MO: score, top reasons, model version
  MO-->>SC: rule hits + anomaly score
  SC->>SC: decide Pass | Hold(reasons) + evidence
  SC->>AU: append decision (same transaction, outbox)
  SC-->>IN: decision
  IN-->>CH: 200 decision
  SC--)CA: PaymentScreened (Hold) via outbox
  CA->>CA: create case
```

Any timeout, error or open circuit breaker in steps 5–10 ends in `Hold(SCREENING_UNAVAILABLE)`.

Synchronous screening on the API path is required because the channel needs the answer before releasing the payment. Case creation is asynchronous through events because it does not block the payment.

## Cross-cutting concerns

| Concern | Approach | Detail document |
|---|---|---|
| Security | OIDC (Keycloak / Entra ID), roles, four-eyes in domain, Key Vault | [SECURITY_DESIGN](../04-engineering/SECURITY_DESIGN.md) |
| Errors | Problem-details responses; fail closed; retries with backoff for events | [ERROR_HANDLING](../04-engineering/ERROR_HANDLING.md) |
| Observability | OpenTelemetry traces; Prometheus metrics; Grafana | [LOGGING_AND_MONITORING](../04-engineering/LOGGING_AND_MONITORING.md) |
| Performance | Candidate search in ES, counters in Redis, timeouts, caching | [PERFORMANCE_STRATEGY](../04-engineering/PERFORMANCE_STRATEGY.md) |
| Data protection | Fake data, masking, no personal data in logs, retention | ADR-0005 |
| Time | UTC everywhere in storage | [CODING_STANDARDS](../04-engineering/CODING_STANDARDS.md) |

## Deployment views

- **Local (default):** `docker compose up` runs everything on a 16 GB laptop. See [DEPLOYMENT_PLAN](../05-delivery/DEPLOYMENT_PLAN.md).
- **Azure demo (optional, week 6):** Azure Container Apps for the app, Azure Database for PostgreSQL (small tier), Key Vault, Entra ID. Kafka and Elasticsearch run as containers, never managed services. Created with Terraform and destroyed after recording. See [ADR-0012](../adr/ADR-0012-zero-cost-hosting.md).

Diagrams: [ARCHITECTURE_DIAGRAMS](ARCHITECTURE_DIAGRAMS.md).
