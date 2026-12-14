# Problem statement

## Monday morning in a compliance team

Amira is a compliance analyst at a Tunisian payment company. Over the weekend the old screening tool raised **400 alerts**. About 390 are innocent customers called "Mohamed Ben Ali" whose name looks like a listed person's, and their payments are stuck. Somewhere in the pile are **2 real cases**:

- a split-up transfer: 5 × 4,900 TND in one hour (called **structuring**: splitting a large amount to stay under a reporting limit), and
- a payment to a company that was added to the UN sanctions list on Friday night.

Then the central bank's inspector calls: *"On 3 March you blocked customer X. Show me exactly why, and which version of the list you used."*

## The problems, stated plainly

| # | Problem | Who feels it | Consequence |
|---|---|---|---|
| P1 | **Too many false positives.** A false positive is an alert on an innocent payment. Arabic names have many valid Latin spellings (Mohamed / Muhammad, Ben / Bin), so naive matching flags everyone with a common name. | Analysts, customers | Hours lost; innocent payments delayed; real cases buried. |
| P2 | **Missed real cases.** A single fuzzy threshold either drowns analysts (too low) or misses true matches (too high). Behaviour like structuring is invisible to name matching. | The bank, the regulator | Fines, licence risk, real harm. |
| P3 | **No explanation.** Alerts say "possible match" with no evidence. | Analysts, inspectors | Slow reviews; decisions cannot be defended. |
| P4 | **Not reproducible.** Lists change daily; nobody records which version a decision used. | Inspectors, auditors | Past decisions cannot be proven. |
| P5 | **Unsafe failure.** When the search engine is down, payments pass unscreened. | The bank | The worst possible failure for a bank. |
| P6 | **One person can approve their own risky decision.** | The bank | Fraud and error go unchecked. |
| P7 | **Logs can be edited silently.** | Auditors | Trust in the record is lost. |

## What a good solution looks like

A low-quality tool gives Amira 400 alerts and no explanation. A high-quality Rased gives her **about 40 alerts, ranked, each with evidence**, catches **both** real cases, and can **replay** the 3 March decision exactly.

| Problem | Rased's answer | Requirement |
|---|---|---|
| P1 | Name normalisation + several matchers + threshold chosen from a measured precision/recall curve | FR-SCR-01, FR-SCR-02, FR-SCR-06, NFR-FUN-01 |
| P2 | Behaviour rules and anomaly model; recall ≥ 98% measured in CI | FR-MON-01..04, NFR-FUN-01 |
| P3 | Evidence stored with every decision; AI explanation with citations | FR-SCR-04, FR-AST-01 |
| P4 | Versioned lists; versions stored with each decision; replay command | FR-LST-02, FR-AUD-03 |
| P5 | Fail closed, tested by stopping Elasticsearch mid-run | FR-SCR-05, NFR-SAFE-01 |
| P6 | Four-eyes rule enforced in the domain | FR-CAS-04 |
| P7 | Hash-chained, append-only audit log with a verifier | FR-AUD-01, FR-AUD-02 |

## Why now, and why this person

The portfolio goal (see [PROJECT_OVERVIEW](PROJECT_OVERVIEW.md)) is to show an employer in Tunisia or the Gulf that the author can build compliance and payments software to bank standards, and can **measure** its quality rather than just list features.

## Honest framing

Rased is a **simulation** of a bank's tool, not one. It uses fake customer data and real public sanctions lists. See [KNOWN_LIMITATIONS](../06-quality/KNOWN_LIMITATIONS.md).
