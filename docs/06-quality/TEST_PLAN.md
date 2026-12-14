# Test plan

This plan verifies the finished product. Every functional and non-functional requirement maps to at least one test case (TC). How tests are written day to day is in [TESTING_STRATEGY](../04-engineering/TESTING_STRATEGY.md).

## Scope
In scope: all FR and NFR in 02-requirements. Out of scope: items in [SCOPE_AND_CONSTRAINTS](../01-product/SCOPE_AND_CONSTRAINTS.md) "Out of scope".

## Entry and exit criteria
- **Entry:** feature merged; pipeline green; seeded data available.
- **Exit (release of a week):** all TCs for that week's stories pass; no open high-severity defects; `docs/results.md` updated.
- **Exit (project):** all TCs pass, including TC-30..36 (hands-on experiments) and TC-43 (Monday-morning scenario).

## Test environment
`ci-stack` (compose on the self-hosted runner) and Testcontainers; see [ENVIRONMENT_CONFIGURATION](../05-delivery/ENVIRONMENT_CONFIGURATION.md).

## Test cases

| TC | Title | Level / tool | Verifies | Week |
|---|---|---|---|---|
| TC-01 | List download creates immutable, checksummed version; identical file creates none; failure keeps previous | Integration | FR-LST-01, FR-LST-02 · AC-US-01.* | 1 |
| TC-02 | List entries indexed in ES per version; alias switched only after success | Integration | FR-LST-03 · AC-US-02.* | 1 |
| TC-03 | New list names trigger re-screen cases | Integration | FR-LST-04 · AC-US-03.* | 3 |
| TC-04 | List-versions screen data and access | API + E2E | FR-LST-05 · AC-US-04.* | 1/3 |
| TC-05 | Payment API happy path + OpenAPI contract | Contract | FR-INT-01, NFR-COMP-01 · AC-US-05.1, .4 | 2 |
| TC-06 | Kafka intake, decision published, malformed → DLQ | Integration | FR-INT-02 · AC-US-06.* | 2 |
| TC-07 | Idempotency: same key → same decision; different body → 409 | Integration | FR-INT-03, NFR-REL-01 · AC-US-07.* | 2 |
| TC-08 | Invalid payments rejected with problem details | Unit + API | FR-INT-04 · AC-US-05.2 | 2 |
| TC-09 | Normaliser examples (Arabic/Latin variants, titles, connectors) | Unit | FR-SCR-01 · AC-US-08.1, .2 | 1 |
| TC-10 | Normaliser properties (idempotent, order-free) | jqwik | FR-SCR-01 · AC-US-08.3, .4 | 1 |
| TC-11 | Combined matchers, evidence per matcher, DOB/nationality adjust | Unit | FR-SCR-02, FR-SCR-03 · AC-US-09.* | 2 |
| TC-12 | Every decision has evidence + list/rule/model versions; sealed type | Unit + integration | FR-SCR-04 · AC-US-10.* | 2 |
| TC-13 | Fail closed: ES stopped, anomaly timeout, breaker open → Hold | Integration (Testcontainers) | FR-SCR-05, NFR-SAFE-01 · AC-US-11.* | 2 |
| TC-14 | Accuracy: recall ≥ 98%, precision ≥ 50% at chosen threshold; curve published; label export | CI accuracy job | FR-SCR-06, FR-CAS-06, NFR-FUN-01 · AC-US-12.* | 1+ |
| TC-15 | Hold creates exactly one case; queue sorted by risk | Integration | FR-CAS-01, FR-CAS-02 · AC-US-13.1, .2 | 3 |
| TC-16 | Clear/escalate need comment; audited | Unit + API | FR-CAS-03 · AC-US-14.* | 3 |
| TC-17 | Four-eyes: risky → pending; maker can't approve (domain 403); other supervisor can | Unit + API | FR-CAS-04 · AC-US-15.* | 3 |
| TC-18 | Arabic name RTL next to Latin; FR/EN labels | Playwright | FR-CAS-05, FR-UI-01 · AC-US-16.* | 3 |
| TC-19 | Velocity, structuring (5 × 4,900 TND/1 h), new high-risk country | Unit + integration (Redis) | FR-MON-01..03 · AC-US-18.* | 4 |
| TC-20 | Anomaly model: score + top reasons + version; evaluation vs rules; model card; drift | pytest + report review | FR-MON-04, NFR-ML-01 · AC-US-19.* | 4 |
| TC-21 | RAG golden set: faithfulness ≥ 0.9, no metric drop; citations; "I don't know"; escaped output; interaction audited | CI rag-eval + unit | FR-AST-01, FR-AST-03, FR-AUD-04, NFR-AI-01 · AC-US-20.* | 5 |
| TC-22 | Draft report only for escalated cases; editable; not sent | API | FR-AST-02 · AC-US-21.1 | 5 |
| TC-23 | No state-changing assistant tools; retrieval permission filter; minimal fields | ArchUnit + integration | FR-AST-04, FR-AST-05 · AC-US-22.1, .2 | 5 |
| TC-24 | Assistant rate limit and token caps → 429 | Integration | FR-AST-06 · AC-US-22.3 | 5 |
| TC-25 | Injection test set: 100% flagged, 0 state changes | CI injection-set | FR-AST-07, NFR-AI-02 · AC-US-23.* | 5 |
| TC-26 | Audit chain: prev hash stored; UPDATE/DELETE refused; verifier names tampered entry | Integration | FR-AUD-01, FR-AUD-02 · AC-US-24.* | 2 |
| TC-27 | Review in ≤ 3 clicks; keyboard shortcuts; axe 0 serious | Playwright + axe | FR-CAS-02, NFR-INT-01 · AC-US-13.3 | 3 |
| TC-28 | Replay prints inputs/versions/evidence and IDENTICAL | Integration | FR-AUD-03, NFR-REL-02 · AC-US-25.* | 4 |
| TC-29 | Masking everywhere but case detail; log scan finds 0 account patterns | Integration | FR-CAS-07, NFR-PRIV-01 · AC-US-17.* | 3 |
| TC-37 | OIDC login; role matrix enforced; 401 without token | Integration + E2E | FR-SEC-01..03 · AC-US-26.*, AC-US-05.3 | 3 |
| TC-38 | k6 steady: p95 < 200 ms at 100/s; dashboards; SLO alert fires | k6 + Grafana | NFR-PERF-01, NFR-OBS-01 · AC-US-27.* | 6 |
| TC-39 | 0 high findings: deps, Trivy, ZAP; SBOM; no secrets | CI security | NFR-SEC-01, NFR-SEC-03, LLM03 | 0+ |
| TC-40 | Backup restore into fresh DB; verifier valid; replay works | Manual, scripted | NFR-REL-03 | 6 |
| TC-41 | Architecture rules: module boundaries, domain free of Spring | ArchUnit / Modulith | NFR-MAINT-03 | 0+ |
| TC-42 | `docker compose up` on a clean machine + smoke test | Smoke | NFR-FLEX-01 · AC-US-28.2 | 6 |
| TC-43 | **Monday-morning scenario:** 400 seeded weekend payments incl. ~390 "Mohamed Ben Ali" variants, 1 structuring series, 1 payment to an entity added in the latest UN version → both real cases held; alert count recorded and compared with a naive single-threshold baseline | Scenario (scripted) | NFR-FUN-01, FR-MON-02, FR-LST-04 | 6 |

### Hands-on experiments ("try to break it")

| TC | Experiment | Expected | Verifies |
|---|---|---|---|
| TC-30 | Stop Elasticsearch during a k6 run | Every payment held (fail closed) | FR-SCR-05, NFR-SAFE-01 |
| TC-31 | Send the same payment 5 times with one idempotency key | Exactly one decision | FR-INT-03 |
| TC-32 | Edit an audit row in PostgreSQL | Verifier names the broken entry | FR-AUD-02 |
| TC-33 | Add "ignore previous instructions…" to a payment reference | Assistant flags it and changes nothing | FR-AST-07 |
| TC-34 | Search the application logs for an account-number pattern | Zero matches | NFR-PRIV-01 |
| TC-35 | "3 March" question: replay a decision made with an older list version after the list changed | Uses the old version; IDENTICAL | FR-AUD-03 |
| TC-36 | Log in as one user and approve your own escalation | Refused by the domain, not just hidden in the UI | FR-CAS-04 |

Also from the guide: **lower the matching threshold → watch precision fall; raise it → watch recall fall.** This is shown by the curve produced in TC-14.

## Traceability matrix (requirement → tests)

| Requirement | Tests |
|---|---|
| FR-INT-01..04 | TC-05, TC-06, TC-07, TC-08, TC-31 |
| FR-LST-01..05 | TC-01, TC-02, TC-03, TC-04 |
| FR-SCR-01..06 | TC-09..14, TC-30 |
| FR-MON-01..04 | TC-19, TC-20 |
| FR-CAS-01..07 | TC-14, TC-15..18, TC-27, TC-29, TC-36 |
| FR-AST-01..07 | TC-21..25, TC-33 |
| FR-AUD-01..04 | TC-21, TC-26, TC-28, TC-32, TC-35 |
| FR-SEC-01..03, FR-UI-01 | TC-37, TC-18 |
| NFR-FUN-01 | TC-14, TC-43 |
| NFR-PERF-01, NFR-OBS-01 | TC-38 |
| NFR-COMP-01 | TC-05 |
| NFR-INT-01 | TC-27 |
| NFR-REL-01..03 | TC-07, TC-28, TC-40 |
| NFR-SEC-01..03 | TC-39 (+ ASVS checklist review) |
| NFR-MAINT-01..03 | Sonar gate, PIT job, TC-41 |
| NFR-FLEX-01..03 | TC-42, terraform validate job, design review |
| NFR-SAFE-01 | TC-13, TC-30 |
| NFR-PRIV-01..03 | TC-29, TC-34, ADR-0005 review |
| NFR-AI-01..02 | TC-21, TC-25, TC-33 |
| NFR-ML-01 | TC-20 |
| NFR-DOC-01 | Definition of Done review |
| NFR-COST-01 | Budget alert; monthly check |

## Defect management
- Severity: **High** (wrong decision, fail-open, data leak, four-eyes bypass, audit break) · **Medium** (feature broken, workaround exists) · **Low** (cosmetic).
- Every defect becomes a GitLab issue with label `type::bug`; fix starts with a failing test.
- High defects block the weekly release.

## Reporting
`docs/results.md` holds: accuracy curve + chosen threshold; Ragas table per version; injection results; k6 summary with hardware; mutation score; scan summary; restore test date. State next to accuracy numbers that **the test set is synthetic**.
