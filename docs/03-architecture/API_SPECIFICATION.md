# API specification

The source of truth is [`api/openapi.yaml`](../../api/openapi.yaml) in the repository (payments since week 2); `PaymentApiIT` checks every request and answer of the tests against it. **OpenAPI** is a standard file format that describes an API; clients and contract tests are generated from it. This document is the human-readable design that the OpenAPI file must match.

## General rules

| Rule | Value |
|---|---|
| Base path | `/api/v1` (version in the path; breaking changes go to `/v2`) |
| Format | JSON, UTF-8. Field names in camelCase |
| Auth (users) | OpenID Connect bearer token (JWT) from Keycloak / Entra ID |
| Auth (payment channels) | OAuth2 client-credentials token of client `rased-channel`, which has the realm role `channel` |
| Money | `{ "amount": "4900.000", "currency": "TND" }`: amount as a **string** so no client turns it into a float |
| Time | ISO 8601 in UTC, e.g. `2026-03-03T09:15:00Z` |
| Errors | RFC 9457 *problem details* (`application/problem+json`) (recommendation) |
| Correlation | `X-Correlation-Id` accepted and returned; also in traces |
| Masking | Account numbers masked in all responses except `GET /cases/{id}` |

## Payments (intake)

### `POST /api/v1/payments`: screen a payment (FR-INT-01, FR-INT-03, FR-INT-04)

Headers: `Authorization`, `Idempotency-Key` (required, 8–128 chars).

```json
{
  "endToEndId": "E2E-2026-000123",
  "debtor":   { "name": "Mohamed Ben Ali", "account": "TN5904018104004942712345", "country": "TN", "customerId": "C-1001",
                "birthYear": 1971, "nationality": "TN" },
  "creditor": { "name": "Acme Trading SARL", "account": "AE070331234567890123456", "country": "AE" },
  "instructedAmount": { "amount": "4900.000", "currency": "TND" },
  "remittanceInformation": "Invoice 2026-17",
  "channel": "TRANSFER",
  "requestedExecutionDate": "2026-03-03"
}
```

Field names follow ISO 20022 concepts (debtor, creditor, instructed amount, remittance information). `channel` ∈ `TRANSFER | WALLET | CARD`. `birthYear` and `nationality` are optional; when sent, they are used as secondary screening checks (FR-SCR-03). Unknown fields are rejected, so a typo can't silently drop data.

`versions.lists` holds every list version searched (one per source). `model` is `none` until the anomaly model joins in week 4.

**200 OK**
```json
{
  "paymentId": "0193a0c2-...",
  "decisionId": "0193a0c3-...",
  "outcome": "HOLD",
  "holdReasons": ["SANCTIONS_MATCH"],
  "riskScore": "0.9300",
  "versions": { "lists": ["OFAC_SDN#3", "UN_CONSOLIDATED#118"], "rules": "thresholds-v2", "model": "none", "monitoring": "rules-v1" },
  "decidedAt": "2026-03-03T09:15:00.120Z"
}
```

| Status | When |
|---|---|
| 200 | Decision made (Pass or Hold). Same body returned for a repeated idempotency key |
| 400 | Validation failed (`type: /problems/validation`) |
| 401 / 403 | Missing, expired or foreign token / token without the needed role |
| 409 | Same idempotency key, different body (`/problems/idempotency-key-reused`) |
| 429 | Rate limited |

If a check fails internally, the API still answers **200 with `outcome: HOLD` and reason `SCREENING_UNAVAILABLE`** (fail closed). It never answers "pass" when unsure, and it does not return a 5xx that a caller might treat as "try later and let it through".

### `GET /api/v1/payments/{paymentId}/decision`
Returns the stored decision (same shape as above). Roles: channel client, analyst, supervisor.

## Kafka topics (FR-INT-02)

| Topic | Key | Value | Producer → consumer |
|---|---|---|---|
| `payments.incoming` | idempotency key | Payment JSON (same as POST body + `idempotencyKey`) | Channel → intake |
| `payments.incoming.dlq` | idempotency key | Original message + error code | intake → operators |
| `screening.decisions` | paymentId | Decision JSON (same as 200 body) | screening (via outbox) → channel |
| `cases.events` | caseId | `CaseOpened`, `CaseClosed` (internal, recommendation) | cases → audit / metrics |

Schemas are documented with AsyncAPI or JSON Schema files under `api/events/` (recommendation).

As built (US-06):
- `screening.decisions` carries the same fields as the 200 answer plus `eventId` (the decision id). Delivery is at least once, so consumers drop duplicates by `eventId`. Decisions of REST payments are published too.
- A message on `payments.incoming` that can never be screened as sent is copied unchanged to `payments.incoming.dlq`, with Kafka headers `rased-error-code` (`UNREADABLE`, `MISSING_IDEMPOTENCY_KEY`, `VALIDATION`, `IDEMPOTENCY_KEY_REUSED`) and, for `VALIDATION`, `rased-error-fields` (field paths, comma separated). Outages (database down) are not dead-lettered: the message is retried with growing waits up to 30 s until it works.

## Cases (FR-CAS-*)

| Method & path | Role | Purpose |
|---|---|---|
| `GET /api/v1/payments?outcome=HOLD&from=…&to=…&q=…&page=0&size=50` | analyst, supervisor | Payment monitoring (built): every screened payment, newest first. Filters, all optional: `outcome` (`PASS` or `HOLD`), `from`/`to` (ISO-8601 times, decision time, `to` excluded), `q` (part of the payment reference or a party name, any case, or a payment id; looks at the 1,000 newest matches). `size` 1–200. Answer: `{ "items": [{ "paymentId", "decisionId", "endToEndId", "receivedAt", "amount", "currency", "channel", "debtor": { "name", "accountMasked", "country" }, "creditor", "outcome", "riskScore", "holdReasons", "decidedAt" }], "page", "size", "total" }`. Accounts are masked only. Payment fields are `null` once retention removed the payment. `400 validation` |
| `GET /api/v1/dashboard?hours=24` | analyst, supervisor | Console counts (built), all measured from stored data: `{ "from", "to", "screened": { "total", "passed", "held" }, "holdReasons": { "SANCTIONS_MATCH": 3, … }, "hourly": [{ "start", "passed", "held" }] (UTC hours, empty ones included), "riskHistogram": [10 counts, one per tenth of risk score], "cases": { every status: count now }, "approvalsWaiting", "listVersions": ["OFAC_SDN#14", …] }`. `hours` 1–720 (default 24); decisions counted by decision time. `400 validation` |
| `GET /api/v1/entities/graph?kind=PARTY\|ACCOUNT\|PAYMENT&key=…` | analyst, supervisor | Entity Explorer (built): the newest 25 payments around a party (name as written, any case), a masked account, or one payment id, as `{ "focus", "nodes": [{ "id", "type" (party, account, payment, country, listed), "label", "props" }], "edges": [{ "id", "source", "target", "relation" }], "truncated" }`. Relations: `OWNS_ACCOUNT`, `INITIATED_TRANSACTION`, `RECEIVED_TRANSACTION`, `LOCATED_IN`, `MATCHED_SANCTIONS_ENTITY`, `SCORED_AGAINST`. Accounts masked only. Parties with the same name are one node (no customer master data). `400 validation` |
| `GET /api/v1/cases?status=OPEN&page=0&size=50` | analyst, supervisor | Ranked alert queue, always highest risk first (then oldest). `status` may repeat; without it: `OPEN` and `IN_REVIEW`. `size` 1–200. Answer: `{ "items": [{ "caseId", "paymentId", "status", "riskScore", "holdReasons", "openedAt" }], "page", "size", "total" }` |
| `GET /api/v1/cases/{caseId}` | analyst, supervisor | Full detail (US-16): `caseId`, `decisionId` (null for a re-screening case), `listMatch` (`listVersion`, `entryRef`, `party`; only for a re-screening case, US-03), `status`, `riskScore`, `holdReasons`, `payment` (amount, currency, channel, reference, message, and `debtor`/`creditor` each with `name` as written, `nameLatin`, `accountMasked`, `account` (full, only here; null for payments stored before US-17), country, birth year, nationality), `decision` (outcome and versions), `evidence[]` (list entry, matched name and tokens, each matcher's score, adjustments, final score, hit), `actions[]` and `approvals[]`. Scores and amounts are strings. Rule hits and anomaly reasons join when those modules exist. `404 not-found` |
| `POST /api/v1/cases/{caseId}/actions` | analyst, supervisor | `{ "action": "CLEAR" \| "ESCALATE", "comment": "..." }` → `200` `{ "caseId", "status", "approvalId" }`. A low-risk clear gives `CLEARED`; an escalate, or a clear with risk at or above `CASES_HIGH_RISK_THRESHOLD` (0.85), gives `PENDING_APPROVAL` and an `approvalId`. The actor is taken from the token. `400 comment-required`, `409 invalid-transition`, `409 concurrent-change` |
| `GET /api/v1/approvals` | supervisor | Pending approvals, oldest first: `[{ "approvalId", "caseId", "paymentId", "proposed", "maker", "makerComment", "riskScore", "holdReasons", "requestedAt" }]` |
| `POST /api/v1/approvals/{approvalId}` | supervisor | `{ "result": "APPROVE" \| "REJECT", "comment": "..." }`. `200` with the case's new status. `403 /problems/four-eyes-violation` if checker = maker; `409 invalid-transition` if already decided |
| `GET /api/v1/cases/export/labels` | admin | Export analyst decisions as labelled pairs (FR-CAS-06, built): `text/csv` download `analyst-labels.csv` in the format of `backend/src/test/resources/screening/labelled-pairs.csv` (`id,name_a,name_b,label,kind`, ids from 100001). Only cases held for a name match alone: cleared → `0`, escalated or reported → `1`; pairs analysts labelled both ways are left out. Holds customers' names: review before adding rows to the set |

## Assistant (FR-AST-*)

| Method & path | Role | Purpose |
|---|---|---|
| `POST /api/v1/cases/{caseId}/assistant/explain` | analyst, supervisor | `{ "question": "Why was this held?" }` (question optional, at most 500 characters). Built (T-5.5) |
| `POST /api/v1/cases/{caseId}/assistant/draft-report` | analyst | Only for `ESCALATED` (or `REPORT_DRAFTED`) cases, else `409 not-escalated`. Returns the draft as text; nothing is saved or sent. Built (T-5.5) |

Response:
```json
{
  "answer": "The payment was held because the creditor name matches OFAC entry 900001 on 3 of 3 tokens [3]. Policy section 4.2 holds matches at or above 0.66 [5].",
  "citations": [
    { "id": 3, "kind": "EVIDENCE", "ref": "case/0193a0c3-…#evidence/0", "version": null },
    { "id": 5, "kind": "POLICY", "ref": "corpus/screening-policy.md#4.2", "version": "8c78a33e…" }
  ],
  "dontKnow": false,
  "injectionFlagged": false,
  "modelVersion": "ollama:llama3.2:3b@a80c4f17acd5",
  "interactionId": "0193…"
}
```
`kind` is `PAYMENT` (the payment's own fields), `EVIDENCE` (what Rased computed for the case: `#decision`, `#evidence/<n>`, `#rule/<RULE>`) or `POLICY` (a corpus section, with the document's SHA-256 as `version`). Only sources the answer cites are listed. "I don't know" answers return `answer: "I don't know based on the available sources."`, `dontKnow: true` and empty citations. `404 not-found`, `400 validation`, `503 assistant-unavailable` (no model answered), `429` when the per-user limit is reached (T-5.6). The answer is plain text: clients show it escaped, never as HTML. `interactionId` names the stored interaction (`assistant_interaction`, T-5.9): every answer is logged with its prompt, sources, model version and answer, and audited as `ASSISTANT_INTERACTION`, before it is returned; if the log can't be written, the call fails instead of answering.

| Method & path | Role | Purpose |
|---|---|---|
| `GET /api/v1/cases/{caseId}/report-draft` | analyst, supervisor | The saved draft `{ "caseId", "text", "updatedBy", "updatedAt" }`; `404` when none was saved |
| `PUT /api/v1/cases/{caseId}/report-draft` | analyst | `{ "text": "..." }` (1 to 20,000 characters). Saves the analyst's edited draft and moves the case to `REPORT_DRAFTED` (`409 invalid-transition` unless `ESCALATED` or `REPORT_DRAFTED`). Audited as `CASE_REPORT_DRAFTED` with the text's SHA-256. Never sent outside Rased |

There is deliberately **no** assistant endpoint that changes a case (FR-AST-04).

## Lists and admin (FR-LST-*, FR-AUD-*)

| Method & path | Role | Purpose |
|---|---|---|
| `GET /api/v1/lists/versions` | admin | Versions with source, date, checksum, counts, added/removed |
| `GET /api/v1/lists/versions/{versionId}/entries?q=…&page=0&size=50` | admin | What a version holds (built), by primary name: `{ "items": [{ "sourceRef", "entityType", "primaryName", "aliases", "birthYear", "nationalities" }], "page", "size", "total" }`. `versionId` like `OFAC_SDN#14` (encode `#` as `%23`); `q` matches the primary name or an alias, any case. `size` 1–200. Unknown version: `404` |
| `POST /api/v1/lists/refresh` | admin | Download every list now, in the background (built): `202` with `{ "status": "STARTED" }`, or `"ALREADY_RUNNING"` when a download is in progress. New versions then show in `GET /versions`. Also runs once on its own at the first start, when no list exists yet |
| `GET /api/v1/audit/entries?before=…&type=…&actor=…&size=50` | admin | Audit Trail (built): entries newest first, optionally of one event type and actor, before a sequence number (paging). `{ "items": [{ "seq", "eventType", "actor", "at", "listVersion", "ruleVersion", "modelVersion", "payload" (the JSON that was hashed), "prevHash", "hash", "hashMatches", "linked" }], "total", "nextBefore" }`. `hashMatches`: the stored hash is the hash of the content; `linked`: `prevHash` is the stored hash of the entry before. `size` 1–200 |
| `GET /api/v1/audit/event-types` | admin | The event types in the chain, sorted (filter values for the screen) |
| `POST /api/v1/audit/verify` | admin | Run chain verifier: `{ "valid": false, "firstBrokenSeq": 18234 }` |
| `GET /api/v1/system/health` | admin | Every health check (database, Redis, Kafka, search, anomaly model, ...) with status and response time in ms, plus the worst status overall. Names and statuses only. |
| `POST /api/v1/decisions/{decisionId}/replay` | admin | Replay (US-25, built): `{ "status": "IDENTICAL", "identical": true, "decisionId", "paymentId", "decidedAt", "inputs": { "debtor", "creditor", "amount", "currency", "channel", "receivedAt" }, "versions": { "lists": ["OFAC_SDN#3", ...], "rules", "model", "monitoring" }, "ruleHits": [...], "original": { "outcome", "holdReasons", "riskScore", "evidence": [...] }, "replayed": {...}, "differences": [], "note" }`. `status` is `IDENTICAL`, `DIFFERENT` or `NOT_REPLAYABLE` (then `replayed` is `null` and `note` says why). Unknown id: `404`. Stores nothing |

CLI equivalent: `java -jar rased.jar replay --decision <id>` prints the same in plain text and exits with 0 (identical), 1 (different), 2 (not replayable) or 3 (unknown decision or bad arguments). It uses the server's database and Elasticsearch settings, on a random port, without the background jobs.

What a replay repeats: the name check, against exactly the list versions the decision recorded (an index Elasticsearch no longer has is rebuilt from PostgreSQL first) and with the scoring rules it recorded. Behaviour rule and anomaly hits are taken from the stored decision, because they depend on the customer's counters at that moment.

## Error format example

```json
{
  "type": "https://rased.example/problems/four-eyes-violation",
  "title": "Approver must differ from maker",
  "status": 403,
  "detail": "User 'karim' made this decision and cannot approve it.",
  "instance": "/api/v1/approvals/0193...",
  "correlationId": "c-7f3a..."
}
```

Error details never contain names or account numbers. The full error catalogue is in [ERROR_HANDLING](../04-engineering/ERROR_HANDLING.md).

## Internal API: anomaly service

`POST http://anomaly:8000/score`: `{ "features": { "logAmount": 8.5, "amountVsUsual": 0.2, "isNight": 0, "txCount1h": 5, "txCount24h": 6, "nearLimitCount6h": 5, "newCountry": 0 } }` → `{ "score": 0.993, "topReasons": [{"feature": "nearLimitCount6h", "contribution": 0.61}, ...], "modelVersion": "anomaly-iforest-1.1.0+seed42" }`. Every feature is required and unknown fields are refused (422); definitions in `ml/rased_ml/features.py`. `GET /health` gives the status and model version. `GET /metrics` gives drift per feature (PSI, Prometheus text format, see `docs/MODEL_CARD.md`). Timeout 50 ms (recommendation); failure → fail closed.

Features sent to the model are numeric and categorical only; no names or account numbers.
