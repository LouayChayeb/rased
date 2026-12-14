# Product requirements (PRD)

This is the product-level view: the capabilities Rased must offer and how we will know they work. The detailed, testable requirements are in [FUNCTIONAL_REQUIREMENTS](../02-requirements/FUNCTIONAL_REQUIREMENTS.md) and [NON_FUNCTIONAL_REQUIREMENTS](../02-requirements/NON_FUNCTIONAL_REQUIREMENTS.md).

## Goals

| ID | Goal | Measured by |
|---|---|---|
| G1 | Catch the payments that must be stopped | Screening recall ≥ 98% on the labelled set (NFR-FUN-01) |
| G2 | Don't bury analysts in false alarms | Screening precision ≥ 50% (NFR-FUN-01) |
| G3 | Don't slow normal payments down | p95 screening time < 200 ms at 100 payments/s (NFR-PERF-01) |
| G4 | Explain and reproduce every decision | Evidence + versions on 100% of decisions; replay gives identical result (NFR-REL-02) |
| G5 | Fail in the safe direction | 100% of payments held when screening cannot run (NFR-SAFE-01) |
| G6 | Make the AI trustworthy | Faithfulness ≥ 0.9; no Ragas metric drops between versions (NFR-AI-01) |
| G7 | Cost nothing to build and run | €0 spent; no card added anywhere (NFR-COST-01) |

**p95** means the 95th percentile: 95% of requests are faster than this number.

## Non-goals

- Not a real bank system; no real customer data.
- No PEP (politically exposed person) screening, adverse-media screening, customer risk scoring, or regulator reporting formats such as goAML. See [SCOPE_AND_CONSTRAINTS](SCOPE_AND_CONSTRAINTS.md).
- No microservices on day one ([ADR-0001](../adr/ADR-0001-modular-monolith.md)).
- The AI never makes or changes a decision.

## Capabilities

| Capability | Description | Priority | Requirements | Week |
|---|---|---|---|---|
| C1 Payment intake | Receive payments via REST and Kafka, ISO 20022-style fields, exactly once | Must | FR-INT-01..04 | 2 |
| C2 Sanctions lists | Download OFAC SDN and UN consolidated lists daily, versioned with checksums; re-screen on change | Must | FR-LST-01..05 | 1, 3 |
| C3 Name screening | Normalise Arabic and Latin names; combine matchers; one explainable score | Must | FR-SCR-01..03, FR-SCR-06 | 1–2 |
| C4 Decision engine | Pass or Hold with evidence and versions; fail closed | Must | FR-SCR-04, FR-SCR-05 | 2 |
| C5 Behaviour monitoring | Velocity, structuring, new high-risk country rules (Redis) | Must | FR-MON-01..03 | 4 |
| C6 Anomaly model | Python model with top reasons, versioned, model card; kept only if it beats rules | Should (first to cut) | FR-MON-04 | 4 |
| C7 Case management | Angular screens, ranked alerts, clear/escalate, four-eyes | Must | FR-CAS-01..07 | 3 |
| C8 AI assistant | RAG explanations with citations, draft report, "I don't know" allowed | Must | FR-AST-01..07 | 5 |
| C9 Audit and replay | Hash-chained log, verifier, replay command | Must | FR-AUD-01..04 | 2, 4 |
| C10 Security and access | OIDC login, roles, masking | Must | FR-SEC-01..03 | 3 |
| C11 Bilingual UI | French and English; Arabic shown right-to-left | Must | FR-UI-01, FR-CAS-05 | 3 |
| C12 Observability | Traces, business dashboards, SLO alert | Must | NFR-OBS-01 | 6 |
| C13 Shop window | README pitch, demo video, results table, C4 diagrams, ADRs | Must | NFR-DOC-01 | 6 |

"Must" means the project is not done without it. "Should" means it may be cut if time runs short. The rule from the guides: **cut features, never tests or docs**, and cut the anomaly model first.

## Release plan

One release per week, each week ending shippable. Details: [DEVELOPMENT_ROADMAP](../05-delivery/DEVELOPMENT_ROADMAP.md). Only finished weeks go on the CV.

## Success criteria for the whole project

1. `docs/results.md` publishes: precision/recall curve and chosen threshold, Ragas scores per version, k6 load numbers.
2. Every item in the "Hands-on: experiments to break it" list passes (see [TEST_PLAN](../06-quality/TEST_PLAN.md), TC-30 to TC-36).
3. The pipeline is green with all quality gates on.
4. A 2-minute demo video exists, and `docker compose up` starts everything with seeded fake data.
