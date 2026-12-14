# Development roadmap

**6 weeks + 2 days**, one developer. Each week ends **shippable**: green pipeline, docs updated, demoable. Put only finished weeks on the CV.

**If time runs short: cut features, never tests or docs.** Cut order: anomaly model (US-19) first, then the Kafka entry point (US-06), then re-screening (US-03) (recommendation for the order after the anomaly model).

```mermaid
flowchart LR
  W0["Week 0 (2 days)<br/>repo, pipeline, gate"] --> W1["Week 1<br/>lists + normaliser<br/>+ accuracy"]
  W1 --> W2["Week 2<br/>intake + decisions<br/>+ fail closed + audit"]
  W2 --> W3["Week 3<br/>cases + auth + UI<br/>+ four-eyes"]
  W3 --> W4["Week 4<br/>behaviour rules<br/>+ anomaly + replay"]
  W4 --> W5["Week 5<br/>RAG assistant<br/>+ evaluation"]
  W5 --> W6["Week 6<br/>load, dashboards,<br/>README, video"]
```

## Week 0 (2 days): foundations before features

| Deliverable | Detail |
|---|---|
| Read FATF Recommendations 6, 10, 16, 20 | 6 targeted sanctions, 10 customer due diligence, 16 wire transfers, 20 suspicious-transaction reports. Notes go into `corpus/` for the assistant later. |
| Test Azure AI access | Record the result in ADR-0004 (design doesn't depend on it). |
| Repo + pipeline + quality gate | GitLab project, branch protection, MR template with Definition of Done, Spotless/Checkstyle/ESLint/Prettier, SonarQube gate, empty Spring Modulith app with ArchUnit tests, Flyway baseline, `docker compose` skeleton. |
| Copy ADRs into `docs/adr/` | ADR-0001..0012 |

**Exit:** pipeline green on an empty app; quality gate enforced.

## Week 1: the watchlist and the normaliser

| Stories | US-01, US-02, US-04, US-08, US-12 |
|---|---|
| Requirements | FR-LST-01..03, FR-LST-05, FR-SCR-01, FR-SCR-06 |
| Exit criteria | OFAC + UN lists versioned with checksums; `NameNormalizer` with property tests; labelled set ≥ 1,000 pairs; **first precision/recall numbers** in `docs/results.md` |

## Week 2: payments in, decisions out

| Stories | US-05, US-06, US-07, US-09, US-10, US-11, US-24 |
|---|---|
| Requirements | FR-INT-01..04, FR-SCR-02..05, FR-AUD-01..02 |
| Exit criteria | API + Kafka intake; idempotency; decision with evidence + versions; **fail-closed test passes**; audit hash chain + verifier |

## Week 3: the analyst's screens

| Stories | US-26, US-13, US-14, US-15, US-16, US-17, US-03 |
|---|---|
| Requirements | FR-SEC-01..02, FR-CAS-01..05, FR-CAS-07, FR-UI-01, FR-LST-04 |
| Exit criteria | Keycloak login + roles; ranked alert queue; clear/escalate; **four-eyes enforced in domain**; FR/EN UI; Arabic RTL Playwright test; masking; **Terraform code passes `terraform validate`** (not applied) |

## Week 4: behaviour and replay

| Stories | US-18, US-19, US-25 |
|---|---|
| Requirements | FR-MON-01..04, FR-AUD-03, FR-CAS-06 |
| Exit criteria | Velocity, structuring, high-risk-country rules on Redis; anomaly model with evaluation vs rules + model card (or documented decision to disable); **replay command** |

## Week 5: the AI assistant

| Stories | US-20, US-21, US-22, US-23 |
|---|---|
| Requirements | FR-AST-01..07, FR-AUD-04 |
| Exit criteria | Hybrid RAG with citations; "I don't know"; **golden-set evaluation in CI** (faithfulness ≥ 0.9); **injection test set** passes; rate limits |

## Week 6: prove it and present it

| Stories | US-27, US-28 |
|---|---|
| Requirements | NFR-PERF-01, NFR-OBS-01, NFR-DOC-01 |
| Exit criteria | k6 load test report; Grafana dashboards + SLO alert; README (pitch, video, results table, C4, ADRs, limits); results page; **optional** Azure deploy with student credit → record demo → `terraform destroy` |

## Milestones

| Milestone | End of | Evidence |
|---|---|---|
| M0 Walking skeleton | Week 0 | Green pipeline, quality gate |
| M1 Measured screening | Week 1 | Precision/recall curve |
| M2 Safe decisions | Week 2 | Fail-closed + audit tests |
| M3 Usable product | Week 3 | Analyst demo end to end |
| M4 Explainable & reproducible | Week 4 | Replay of a past decision |
| M5 Trustworthy AI | Week 5 | Ragas table |
| M6 Portfolio-ready | Week 6 | README, video, results |

## Note on differences between the two guides
The quality guide put the Azure deploy in week 3. The newer zero-cost checklist moved it: Terraform is only validated in week 3, and the deploy is optional in week 6. This roadmap follows the zero-cost checklist (ADR-0012).
