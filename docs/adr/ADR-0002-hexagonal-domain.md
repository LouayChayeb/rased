# ADR-0002: Hexagonal domain, records and a sealed decision type

- **Status:** Accepted
- **Date:** 2026-12-14
- **Related requirements:** FR-SCR-04, NFR-MAINT-01, NFR-MAINT-02, NFR-REL-02

## Context
Common bugs in payment code: `double` rounds money wrong (0.1 + 0.2 ≠ 0.3), string statuses allow typos ("CLEARD"), and business rules hide in controllers where they can't be tested alone. Replay (ADR-0009) also needs the decision logic to be a pure function.

## Decision
- **Hexagonal layout:** business logic in `domain` packages with no Spring, JPA or HTTP code. Adapters (REST, Kafka, database, Elasticsearch, Redis, LLM) plug in through ports (interfaces).
- **Value objects as Java records:** `Money(BigDecimal, Currency)`, `PartyName`, `ListVersionId`, `Versions`.
- **Decisions as a sealed type:** `Decision = Pass | Hold(reasons)`, so the compiler forces every case to be handled.
- Domain tests run **without Spring starting**.

## Alternatives considered
| Option | Why not |
|---|---|
| Layered "controller-service-repository" with JPA entities as the model | Framework leaks into logic; slow tests; harder replay |
| Enum or string status for decisions | Can't carry reasons/evidence type-safely |

## Consequences
- A bit more mapping code between domain records and JPA entities.
- Fast, focused unit and mutation tests (PIT ≥ 70% target is realistic).

## How we'll know it was right
ArchUnit rule "domain depends only on domain and shared" passes; domain test suite runs in seconds.
