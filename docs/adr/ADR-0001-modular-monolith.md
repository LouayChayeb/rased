# ADR-0001: Modular monolith with Spring Modulith, no microservices

- **Status:** Accepted
- **Date:** 2026-12-14
- **Related requirements:** NFR-MAINT-03, NFR-FLEX-03

## Context
Rased has seven clear responsibilities (intake, lists, screening, monitoring, cases, assistant, audit). It is built by one person in six weeks on a 16 GB laptop. Microservices would mean many deployments, network failures between them, distributed transactions, and weeks lost on plumbing instead of screening quality. Interviewers will ask why a one-person project needed microservices.

## Decision
Build **one Spring Boot application** split into seven strict modules using **Spring Modulith**. Modules talk only through published interfaces (`api` packages) and events. ArchUnit and Spring Modulith verification tests fail the build when a module reaches into another module's internals.

The Python anomaly model is a separate process for language reasons, not for architecture style (ADR-0011).

## Alternatives considered
| Option | Why not |
|---|---|
| Microservices per module | Operational cost, network failure modes, no team to own them |
| Plain monolith without enforced modules | Boundaries erode; hard to split later; no proof of design discipline |

## Consequences
- One deployable, one database (schemas per module), simple local run.
- Boundaries must be guarded by tests, not good intentions.
- Any module can be extracted later: its API and events already define the contract.

## How we'll know it was right
Architecture tests stay green (TC-41); no feature required breaking a boundary; the app runs with `docker compose up`.
