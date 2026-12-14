# Architecture decision records (ADRs)

An **ADR** is a one-page note saying what was decided, why, and what was rejected. They are numbered and never deleted: if a decision changes, a new ADR *supersedes* the old one.

| ADR | Title | Status |
|---|---|---|
| [ADR-0001](ADR-0001-modular-monolith.md) | Modular monolith with Spring Modulith, no microservices | Accepted |
| [ADR-0002](ADR-0002-hexagonal-domain.md) | Hexagonal domain, records and sealed decision type | Accepted |
| [ADR-0003](ADR-0003-fail-closed.md) | Fail closed: no result means Hold | Accepted |
| [ADR-0004](ADR-0004-llm-provider.md) | LLM provider: local Ollama first, Gemini free tier as cloud adapter | Accepted |
| [ADR-0005](ADR-0005-data-retention.md) | Personal data and retention | Accepted |
| [ADR-0006](ADR-0006-sanctions-list-sources.md) | Sanctions sources (OFAC + UN) and list versioning | Accepted |
| [ADR-0007](ADR-0007-name-matching.md) | Name matching: normalise, Elasticsearch candidates, combined scoring | Accepted |
| [ADR-0008](ADR-0008-intake-idempotency-outbox.md) | Kafka + REST intake, idempotency key and outbox | Accepted |
| [ADR-0009](ADR-0009-audit-hash-chain-replay.md) | Hash-chained audit log and replay | Accepted |
| [ADR-0010](ADR-0010-rag-pgvector-hybrid.md) | RAG on PostgreSQL + pgvector with hybrid search | Accepted |
| [ADR-0011](ADR-0011-anomaly-model-service.md) | Anomaly model as a separate Python service, kept only if it beats rules | Accepted |
| [ADR-0012](ADR-0012-zero-cost-hosting.md) | Zero-cost hosting: local first, optional Azure student demo | Accepted |

The guides ask for 8–12 ADRs in the repo's `docs/adr/`. They now live there. Use [TEMPLATE.md](TEMPLATE.md) for new ones.
