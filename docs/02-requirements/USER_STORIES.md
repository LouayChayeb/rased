# User stories

Format: **As a** role, **I want** something, **so that** benefit. Each story names its requirements, its acceptance criteria (in [ACCEPTANCE_CRITERIA](ACCEPTANCE_CRITERIA.md)) and its roadmap week. Points use a simple scale (1, 2, 3, 5, 8) for relative size; they are a recommendation to help planning.

In GitLab, each story becomes **one issue** and **one merge request** (see [GIT_WORKFLOW](../05-delivery/GIT_WORKFLOW.md)).

## Epic E1: Sanctions lists (week 1)

| ID | Story | Requirements | Pts |
|---|---|---|---|
| US-01 | As an **admin**, I want the OFAC and UN lists downloaded daily and stored as checksummed versions, so that every decision can say which list it used. | FR-LST-01, FR-LST-02 | 5 |
| US-02 | As the **screening module**, I want each list version's entries indexed in Elasticsearch, so that candidate names are found fast. | FR-LST-03 | 3 |
| US-03 | As an **analyst**, I want existing customers re-screened when new names are added, so that a company listed on Friday night is caught on Monday. | FR-LST-04 | 3 |
| US-04 | As an **admin**, I want a list-versions screen, so that I can see what changed and when. | FR-LST-05 | 2 |

## Epic E2: Name screening (weeks 1–2)

| ID | Story | Requirements | Pts |
|---|---|---|---|
| US-08 | As an **analyst**, I want "محمد بن علي", "Mohamed Ben Ali" and "BEN ALI, Muhammad" treated as the same name, so that spelling doesn't decide who gets caught. | FR-SCR-01 | 5 |
| US-09 | As an **analyst**, I want several matchers combined into one score, with date of birth and nationality as secondary checks, so that I get fewer false alerts without missing true matches. | FR-SCR-02, FR-SCR-03 | 5 |
| US-12 | As the **developer**, I want precision and recall measured on a labelled set in CI and the threshold chosen from the curve, so that accuracy is proven and can't silently regress. | FR-SCR-06, FR-CAS-06 | 5 |

## Epic E3: Intake and decisions (week 2)

| ID | Story | Requirements | Pts |
|---|---|---|---|
| US-05 | As a **payment channel**, I want to submit a payment through a documented, authenticated API and get Pass or Hold back, so that I can integrate easily. | FR-INT-01, FR-INT-04, FR-SEC-03 | 3 |
| US-06 | As a **payment channel**, I want to publish payments to Kafka, so that high-volume streams are screened too. | FR-INT-02 | 3 |
| US-07 | As a **payment channel**, I want retries with the same idempotency key to return the original decision, so that a payment is never screened twice. | FR-INT-03 | 3 |
| US-10 | As an **inspector**, I want every decision to carry its evidence and the list, rule and model versions, so that I can see exactly why. | FR-SCR-04 | 3 |
| US-11 | As the **bank**, I want payments held when screening can't run, so that nothing passes unscreened. | FR-SCR-05 | 3 |
| US-24 | As an **auditor**, I want an append-only, hash-chained log with a verifier, so that any secret edit is detected. | FR-AUD-01, FR-AUD-02 | 5 |

## Epic E4: Case management (week 3)

| ID | Story | Requirements | Pts |
|---|---|---|---|
| US-26 | As a **user**, I want to log in with my company account and see only what my role allows, so that access is controlled. | FR-SEC-01, FR-SEC-02 | 3 |
| US-13 | As an **analyst**, I want held payments as alerts sorted by risk, reviewable in ≤ 3 clicks, so that I handle the riskiest first. | FR-CAS-01, FR-CAS-02 | 5 |
| US-14 | As an **analyst**, I want to clear or escalate with a comment, so that my reasoning is recorded. | FR-CAS-03 | 2 |
| US-15 | As a **supervisor**, I want risky decisions to need my approval and never allow self-approval, so that no one acts alone on risky cases. | FR-CAS-04 | 3 |
| US-16 | As an **analyst in Tunis**, I want the UI in French and Arabic names shown correctly right-to-left next to the Latin form, so that I read names without errors. | FR-CAS-05, FR-UI-01 | 3 |
| US-17 | As a **data protection officer**, I want account numbers masked everywhere except the case screen, so that personal data isn't exposed. | FR-CAS-07 | 2 |

## Epic E5: Behaviour monitoring and replay (week 4)

| ID | Story | Requirements | Pts |
|---|---|---|---|
| US-18 | As an **analyst**, I want velocity, structuring and new-high-risk-country rules, so that split-up transfers like 5 × 4,900 TND are caught. | FR-MON-01..03 | 5 |
| US-19 | As an **analyst**, I want an anomaly score with its top reasons and model version, so that unusual patterns are caught and explained. (First story to cut if late.) | FR-MON-04 | 8 |
| US-25 | As an **admin**, I want a replay command that reproduces any past decision, so that I can answer the inspector's "3 March" question. | FR-AUD-03 | 3 |

## Epic E6: AI assistant (week 5)

| ID | Story | Requirements | Pts |
|---|---|---|---|
| US-20 | As an **analyst**, I want the assistant to explain an alert in plain words with citations, and say "I don't know" when unsure, so that I understand it faster without being misled. | FR-AST-01, FR-AST-03, FR-AUD-04 | 8 |
| US-21 | As an **analyst**, I want a drafted suspicious-activity report I can edit, so that I save writing time. | FR-AST-02 | 3 |
| US-22 | As the **bank**, I want the assistant unable to change anything, limited to what each user may see, and rate-limited, so that it can't cause harm or cost. | FR-AST-04, FR-AST-05, FR-AST-06 | 3 |
| US-23 | As the **bank**, I want text hidden in payment fields never obeyed and flagged, so that criminals can't manipulate the assistant. | FR-AST-07 | 3 |

## Epic E7: Operate and present (week 6)

| ID | Story | Requirements | Pts |
|---|---|---|---|
| US-27 | As an **admin**, I want dashboards with business metrics and an alert when the SLO is at risk, proven by a load test, so that slowdowns are noticed before users do. | NFR-OBS-01, NFR-PERF-01 | 5 |
| US-28 | As a **recruiter**, I want a README with a 30-second pitch, a demo video and a results table, so that I understand the project in 30 seconds. | NFR-DOC-01 | 3 |

## Story map by week

| Week | Stories |
|---|---|
| 1 | US-01, US-02, US-04, US-08, US-12 (first numbers) |
| 2 | US-05, US-06, US-07, US-09, US-10, US-11, US-24 |
| 3 | US-26, US-13, US-14, US-15, US-16, US-17, US-03 |
| 4 | US-18, US-19, US-25 |
| 5 | US-20, US-21, US-22, US-23 |
| 6 | US-27, US-28 |

US-03 (re-screen) moves to week 3 because it needs `cases` to exist to create alerts (recommendation).
