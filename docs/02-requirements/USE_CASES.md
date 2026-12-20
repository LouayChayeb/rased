# Use cases

A use case describes one goal an actor reaches with the system, step by step, including what happens when things go wrong.

## Actors

| Actor | Kind | Role in Keycloak |
|---|---|---|
| Payment channel | System | OAuth2 client |
| Amira, analyst | Human | `analyst` |
| Karim, supervisor | Human | `supervisor` |
| Sami, admin | Human | `admin` |
| Scheduler | System (time) | – |
| Inspector | External, via admin | – |

## Overview

```mermaid
flowchart LR
  PC([Payment channel]) --- UC01[UC-01 Screen payment via API]
  PC --- UC02[UC-02 Screen payment via Kafka]
  SCH([Scheduler]) --- UC03[UC-03 Refresh sanctions lists]
  SCH --- UC08[UC-08 Verify audit chain]
  UC03 -.includes.-> UC10[UC-10 Re-screen customers]
  AN([Analyst]) --- UC04[UC-04 Review an alert]
  AN --- UC06[UC-06 Ask assistant to explain]
  AN --- UC07[UC-07 Draft report]
  SUP([Supervisor]) --- UC05[UC-05 Approve risky decision]
  UC04 -.extends.-> UC05
  AD([Admin]) --- UC03
  AD --- UC08
  AD --- UC09[UC-09 Replay a past decision]
```

---

## UC-01 Screen a payment received through the API

- **Actor:** Payment channel. **Requirements:** FR-INT-01, FR-INT-03, FR-INT-04, FR-SCR-01..05, FR-MON-01..04, FR-AUD-01.
- **Precondition:** The channel has a valid access token; at least one list version is loaded.
- **Main flow:**
  1. The channel sends `POST /api/v1/payments` with an `Idempotency-Key` header.
  2. `intake` validates the payment and stores it with the key.
  3. `screening` normalises the debtor and creditor names and finds candidates in Elasticsearch for the current list version.
  4. `screening` scores candidates and applies secondary checks.
  5. `monitoring` updates Redis counters, evaluates behaviour rules and gets an anomaly score.
  6. The decision engine combines results into `Pass` or `Hold(reasons)` with evidence and versions.
  7. `audit` appends the decision to the hash chain; an event is written to the outbox.
  8. The API returns the decision.
- **Alternative flows:**
  - **1a. Same idempotency key seen before:** return the stored decision; nothing new is created.
  - **2a. Invalid payment:** return `400` with a problem-details body; nothing is screened.
  - **3a–5a. A check fails or times out:** decision is `Hold(SCREENING_UNAVAILABLE)` (fail closed).
  - **6a. Hold:** `cases` creates a case (see UC-04).
- **Postcondition:** Exactly one decision exists for the payment, with evidence and versions, and is in the audit chain.

## UC-02 Screen a payment received through Kafka

Same as UC-01, except the payment arrives on topic `payments.incoming` and the decision is published to `screening.decisions` through the outbox. **Requirements:** FR-INT-02, FR-INT-03.
- **Alternative:** a malformed message goes to `payments.incoming.dlq` (dead-letter topic: a holding topic for messages that can't be processed) and is logged without personal data.

## UC-03 Refresh sanctions lists

- **Actor:** Scheduler (daily) or Admin (on demand). **Requirements:** FR-LST-01..03, FR-LST-05.
- **Main flow:**
  1. `lists` downloads the OFAC SDN and UN consolidated files.
  2. It computes the SHA-256 checksum. If it equals the latest version's, it stops (no new version).
  3. It stores the raw file and a new list version record.
  4. It parses entries and indexes them in Elasticsearch under the new version.
  5. It switches the "current version" pointer only after indexing succeeds.
  6. It publishes `ListVersionPublished` (triggers UC-10) and writes an audit entry.
- **Alternative:** download or parse fails → keep the previous version current, raise an operational alert. Screening continues with the previous version, which is recorded in each decision.

## UC-04 Review an alert

- **Actor:** Analyst. **Requirements:** FR-CAS-01..03, FR-CAS-05, FR-CAS-07.
- **Main flow:**
  1. Amira opens the alert queue, sorted by risk score.
  2. She opens an alert (click 1): payment, names in original script and Latin form, evidence table, behaviour reasons, versions.
  3. Optionally she asks the assistant to explain (UC-06).
  4. She chooses **Clear** or **Escalate** (click 2, or keyboard shortcut), writes a comment and confirms (click 3).
  5. If the decision is not risky, the case closes and is audited.
- **Alternative:** **5a. Risky decision:** the case moves to `PENDING_APPROVAL` (UC-05).

## UC-05 Approve a risky decision (four-eyes)

- **Actor:** Supervisor. **Requirements:** FR-CAS-04.
- **Main flow:** Karim opens the approval queue, reviews the maker's decision and evidence, and approves or rejects with a comment. The case is closed (approved) or returned to the analyst (rejected). Both are audited.
- **Exception:** if Karim was the maker, the domain refuses with `403 FOUR_EYES_VIOLATION`, even if the UI was bypassed.

## UC-06 Ask the assistant to explain an alert

- **Actor:** Analyst. **Requirements:** FR-AST-01, FR-AST-03..07, FR-AUD-04.
- **Main flow:** Amira clicks "Explain". The assistant retrieves the alert evidence, rule descriptions, screening policy and FATF text the user may see; it answers in plain language with citations. The interaction is logged.
- **Alternatives:** no supporting source → "I don't know". Injection text in payment fields → flagged as suspicious; nothing changes. Rate limit reached → `429` with retry time.

## UC-07 Draft a suspicious-activity report

- **Actor:** Analyst. **Requirements:** FR-AST-02.
- **Main flow:** For an escalated case, Amira clicks "Draft report". The assistant produces a draft with cited facts. She edits and saves it to the case. Nothing is sent outside Rased.

## UC-08 Verify the audit chain

- **Actor:** Scheduler (nightly) or Admin. **Requirements:** FR-AUD-02.
- **Main flow:** The verifier recomputes each entry's hash in order and compares it with the stored hash. It reports "chain valid" or the first broken entry ID, and raises an alert if broken.

## UC-09 Replay a past decision

- **Actor:** Admin (for an inspector). **Requirements:** FR-AUD-03.
- **Main flow:**
  1. Sami runs `rased replay --decision=<id>` (or the admin endpoint).
  2. The system loads the stored payment and the list, rule and model versions used.
  3. It re-runs screening as a pure function and compares the new result with the stored one.
  4. It prints a report: inputs, versions, evidence, and `IDENTICAL` or the differences.

## UC-10 Re-screen customers after a list change

- **Actor:** System (triggered by UC-03). **Requirements:** FR-LST-04.
- **Main flow:** For names added in the new version, find existing customers (counterparties seen in past payments) who match; create a case for each match with reason `LIST_UPDATE_MATCH`.
