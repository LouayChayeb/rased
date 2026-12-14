# Functional requirements

Each requirement says what the software **must** do. IDs are stable: stories, acceptance criteria and tests refer to them. Priority: **M** = must, **S** = should (may be cut if time runs short).

The "Story" column links to [USER_STORIES](USER_STORIES.md); the "Test" column links to [TEST_PLAN](../06-quality/TEST_PLAN.md).

## intake: payments arrive

| ID | Requirement | Pri | Story | Test |
|---|---|---|---|---|
| FR-INT-01 | The system shall accept a payment through `POST /api/v1/payments` with fields modelled on ISO 20022 (debtor, creditor, amounts, currency, remittance information, channel). | M | US-05 | TC-05 |
| FR-INT-02 | The system shall consume payments from the Kafka topic `payments.incoming` and screen them like API payments. | M | US-06 | TC-06 |
| FR-INT-03 | Each payment shall carry an idempotency key (a unique ID per request). A payment received again with the same key shall return the original decision and create no new decision or case. | M | US-07 | TC-07, TC-31 |
| FR-INT-04 | Invalid payments (missing fields, unknown currency, negative amount) shall be rejected with a structured error, and never silently passed. | M | US-05 | TC-08 |

## lists: the watchlist

| ID | Requirement | Pri | Story | Test |
|---|---|---|---|---|
| FR-LST-01 | The system shall download the OFAC SDN list and the UN Security Council consolidated list once a day, and on demand by an admin. | M | US-01 | TC-01 |
| FR-LST-02 | Each download shall be stored as a new, immutable list version with a checksum (SHA-256), source URL and download time. An unchanged file shall not create a new version. | M | US-01 | TC-01 |
| FR-LST-03 | Entries of each version (names, aliases, date of birth, nationality) shall be parsed and indexed in Elasticsearch for candidate search. | M | US-02 | TC-02 |
| FR-LST-04 | When a new list version adds names, existing customers shall be re-screened against the new names. | M | US-03 | TC-03 |
| FR-LST-05 | Admins shall see a "list versions" screen: version, source, date, checksum, entry count, changes since the previous version. | M | US-04 | TC-04 |

## screening: the X-ray

| ID | Requirement | Pri | Story | Test |
|---|---|---|---|---|
| FR-SCR-01 | Names shall be normalised before matching: Unicode NFKC → Arabic-to-Latin transliteration (ICU) → lowercase, strip accents and titles (Dr, Sheikh, Haj) → mark connector tokens (ben/bin/ibn, abd/abdel/abdul, al/el) → order-free token set. | M | US-08 | TC-09, TC-10 |
| FR-SCR-02 | Candidates found in Elasticsearch shall be scored by combining exact alias match, token-set match, Jaro-Winkler per token, and phonetic match into one score. | M | US-09 | TC-11 |
| FR-SCR-03 | Date of birth and nationality, when present, shall be used as secondary checks that lower the score of a name match with a different birth year or nationality. | M | US-09 | TC-11 |
| FR-SCR-04 | Every decision shall be `Pass` or `Hold(reasons)` and shall store the evidence (matched tokens, per-matcher scores, final score) and the list version, rule version and model version used. | M | US-10 | TC-12 |
| FR-SCR-05 | If any check cannot produce a result (timeout, error, circuit breaker open), the decision shall be `Hold` with reason `SCREENING_UNAVAILABLE`. A payment is never passed unscreened (fail closed). | M | US-11 | TC-13, TC-30 |
| FR-SCR-06 | The match threshold shall be configurable and chosen from the measured precision/recall curve on the labelled set. | M | US-12 | TC-14 |

## monitoring: behaviour over time

| ID | Requirement | Pri | Story | Test |
|---|---|---|---|---|
| FR-MON-01 | **Velocity rule:** hold when a customer's payment count or total amount in a sliding window exceeds a configured limit (live counters in Redis). | M | US-18 | TC-19 |
| FR-MON-02 | **Structuring rule:** hold when several payments just under a reporting limit occur in a short window (example: 5 × 4,900 TND in one hour). | M | US-18 | TC-19 |
| FR-MON-03 | **New high-risk country rule:** hold when a customer pays to a high-risk country for the first time. | M | US-18 | TC-19 |
| FR-MON-04 | The anomaly model (Python service) shall return a score, its top reasons (feature contributions) and its model version for each payment. | S | US-19 | TC-20 |

## cases: the search room

| ID | Requirement | Pri | Story | Test |
|---|---|---|---|---|
| FR-CAS-01 | Every `Hold` decision shall create exactly one case (alert) linked to the payment and decision. | M | US-13 | TC-15 |
| FR-CAS-02 | The alert list shall be sorted by risk score; an alert can be reviewed in ≤ 3 clicks; keyboard shortcuts exist for clear and escalate. | M | US-13 | TC-15, TC-27 |
| FR-CAS-03 | An analyst can **clear** or **escalate** a case with a mandatory comment. | M | US-14 | TC-16 |
| FR-CAS-04 | **Four-eyes rule:** risky decisions need approval by a second user who is not the maker. Enforced in the domain, not only in the UI. Risky = clearing a case whose sanctions score is at or above the high-risk threshold, and any escalation (recommendation for the exact definition). | M | US-15 | TC-17, TC-36 |
| FR-CAS-05 | Each name shall be shown in its original script next to its Latin form, with correct right-to-left display (`dir="auto"`). | M | US-16 | TC-18 |
| FR-CAS-06 | Each analyst decision (clear or escalate) shall be exportable as a labelled example to feed the labelled set for threshold tuning. | S | US-12 | TC-14 |
| FR-CAS-07 | Account numbers shall be masked everywhere except the case screen (`TN59 •••• 1234`). | M | US-17 | TC-29 |

## assistant: the officer's manual

| ID | Requirement | Pri | Story | Test |
|---|---|---|---|---|
| FR-AST-01 | For a case, the assistant shall explain in plain language why it fired, citing the exact rule, list entry or policy document. | M | US-20 | TC-21 |
| FR-AST-02 | The assistant shall draft a suspicious-activity report for the analyst to edit. The draft is never submitted automatically. | M | US-21 | TC-22 |
| FR-AST-03 | Every claim must have a citation; otherwise the assistant answers "I don't know". | M | US-20 | TC-21 |
| FR-AST-04 | The assistant shall have no tools or permissions that change state (no clear, escalate or edit). | M | US-22 | TC-23 |
| FR-AST-05 | Retrieval shall be filtered by the user's permissions before ranking. | M | US-22 | TC-23 |
| FR-AST-06 | Per-user request rate limits and token caps shall apply (Redis). | M | US-22 | TC-24 |
| FR-AST-07 | Payment text shall be passed as clearly marked data, never as instructions; suspected injection text shall be flagged in the answer. | M | US-23 | TC-25, TC-33 |

## audit: the logbook

| ID | Requirement | Pri | Story | Test |
|---|---|---|---|---|
| FR-AUD-01 | Every decision and human action shall be written to an append-only audit table where each entry stores the hash of the previous one (hash chain), plus who, what, when (UTC), list/rule/model versions and evidence. | M | US-24 | TC-26 |
| FR-AUD-02 | A nightly verifier job (also runnable on demand) shall check the chain and name the first broken entry. | M | US-24 | TC-26, TC-32 |
| FR-AUD-03 | A `replay` command shall re-run a past decision with its stored inputs and versions and report whether the result is identical. | M | US-25 | TC-28, TC-35 |
| FR-AUD-04 | Every assistant interaction shall be logged: prompt, sources, model version and answer. | M | US-20 | TC-21 |

## security and UI

| ID | Requirement | Pri | Story | Test |
|---|---|---|---|---|
| FR-SEC-01 | Users shall log in with OpenID Connect (Keycloak locally, Microsoft Entra ID on Azure). | M | US-26 | TC-37 |
| FR-SEC-02 | Access shall be role-based: `analyst`, `supervisor`, `admin` (see STAKEHOLDERS_AND_PERSONAS). | M | US-26 | TC-37 |
| FR-SEC-03 | API callers (payment channels) shall authenticate with an OAuth2 client-credentials token (recommendation). | M | US-05 | TC-37 |
| FR-UI-01 | The interface shall be available in French and English (Angular i18n). | M | US-16 | TC-18 |

## Traceability summary

| Module | Requirements | Week built |
|---|---|---|
| lists | FR-LST-01..03, FR-LST-05 (wk 1); FR-LST-04 re-screen (wk 3, needs cases) | 1, 3 |
| screening | FR-SCR-01..06 | 1–2 |
| intake | FR-INT-01..04 (FR-SEC-03 client auth added in wk 3) | 2, 3 |
| audit | FR-AUD-01..02 (wk 2), FR-AUD-03 (wk 4), FR-AUD-04 (wk 5) | 2, 4, 5 |
| cases + security + UI | FR-CAS-01..05, FR-CAS-07, FR-SEC-01..03, FR-UI-01 (wk 3); FR-CAS-06 label export (wk 4) | 3, 4 |
| monitoring | FR-MON-01..04 | 4 |
| assistant | FR-AST-01..07 | 5 |
