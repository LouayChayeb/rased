# Data model

## Stores and what lives where

| Store | Holds | Why this store |
|---|---|---|
| **PostgreSQL** | Payments, decisions, evidence, list versions and entries, cases, approvals, audit chain, outbox, RAG chunks with embeddings (pgvector) | Source of truth; transactions; one database to back up |
| **Elasticsearch** | A search copy of list entries per version | Fast fuzzy and phonetic candidate search |
| **Redis** | Sliding-window counters per customer, rate limits | Very fast in-memory reads and writes |
| **Git** | Rule files, labelled sets, RAG corpus, golden set, model cards | Reviewed, versioned with the code |
| **Object/file storage** | Raw list downloads, model files | Immutable originals for replay |

Elasticsearch and Redis can be rebuilt from PostgreSQL + Git. Only PostgreSQL needs backups (recommendation: also keep raw list files).

## Conventions

- Primary keys: UUID (version 7, time-ordered; recommendation) except `audit_entry.seq` (bigint sequence).
- All timestamps: `timestamptz`, stored in UTC.
- Money: `numeric(19,4)` + `char(3)` currency. Never floating point.
- Schema per module (`intake`, `lists`, `screening`, `cases`, `assistant`, `audit`) so ownership is visible (recommendation).
- Every change through a Flyway migration (`V<n>__<description>.sql`), never edited after merge.

## Entity-relationship diagram

```mermaid
erDiagram
  PAYMENT ||--|| SCREENING_DECISION : "screened as"
  PAYMENT {
    uuid id PK
    text idempotency_key UK
    char body_hash
    text end_to_end_id
    text debtor_name
    text debtor_account_masked
    char debtor_country
    text debtor_customer_id
    int debtor_birth_year
    char debtor_nationality
    text creditor_name
    text creditor_account_masked
    char creditor_country
    text creditor_customer_id
    int creditor_birth_year
    char creditor_nationality
    numeric amount
    char currency
    text remittance_info
    text channel
    date requested_execution_date
    timestamptz received_at
  }
  LIST_VERSION ||--o{ LIST_ENTRY : contains
  LIST_VERSION ||--|| LIST_VERSION_FILE : "raw file"
  LIST_CURRENT }o--|| LIST_VERSION : "points to"
  LIST_VERSION {
    uuid id PK
    text source
    bigint sequence
    text checksum_sha256
    text source_url
    int entry_count
    timestamptz downloaded_at
  }
  LIST_VERSION_FILE {
    uuid list_version_id PK
    bytea content
  }
  LIST_CURRENT {
    text source PK
    uuid list_version_id FK
    timestamptz switched_at
  }
  LIST_ENTRY ||--o{ LIST_ALIAS : has
  LIST_ENTRY {
    uuid id PK
    uuid list_version_id FK
    text source_ref
    text entity_type
    text primary_name
    date date_of_birth
    int birth_year
    text_array nationalities
  }
  LIST_ALIAS {
    uuid id PK
    uuid list_entry_id FK
    text alias
    text normalised_tokens
  }
  SCREENING_DECISION ||--o{ DECISION_EVIDENCE : "explained by"
  SCREENING_DECISION {
    uuid id PK
    uuid payment_id UK
    text outcome
    text_array hold_reasons
    text_array list_versions
    text rule_version
    text model_version
    numeric risk_score
    timestamptz decided_at
  }
  DECISION_EVIDENCE {
    uuid id PK
    uuid decision_id FK
    int position
    text party
    text list_version
    text list_entry_ref
    text matched_name
    text_array matched_tokens
    jsonb matcher_scores
    numeric name_score
    jsonb adjustments
    numeric final_score
    boolean hit
  }
  SCREENING_DECISION ||--o| CASE : "creates if Hold"
  CASE ||--o{ CASE_ACTION : has
  CASE ||--o{ APPROVAL : needs
  CASE ||--o| REPORT_DRAFT : has
  CASE {
    uuid id PK
    uuid decision_id UK
    uuid payment_id
    text status
    numeric risk_score
    text_array hold_reasons
    text assigned_to
    timestamptz opened_at
    timestamptz closed_at
  }
  CASE_ACTION {
    uuid id PK
    uuid case_id FK
    text action
    text actor
    text comment
    boolean risky
    timestamptz at
  }
  APPROVAL {
    uuid id PK
    uuid case_action_id FK
    text maker
    text checker
    text result
    text comment
    timestamptz at
  }
  REPORT_DRAFT {
    uuid id PK
    uuid case_id FK
    text body
    uuid interaction_id
    text edited_by
    timestamptz updated_at
  }
  AUDIT_ENTRY {
    bigint seq PK
    text event_type
    text actor
    json payload
    text list_version
    text rule_version
    text model_version
    timestamptz at
    char64 prev_hash
    char64 hash UK
  }
  OUTBOX_EVENT {
    uuid id PK
    text topic
    text event_key
    json payload
    timestamptz created_at
    timestamptz published_at
  }
  RAG_DOCUMENT ||--o{ RAG_CHUNK : "split into"
  RAG_DOCUMENT {
    uuid id PK
    text source_path UK
    text title
    text version_checksum
    text access_scope
    text embedding_model
    timestamptz ingested_at
  }
  RAG_CHUNK {
    uuid id PK
    uuid document_id FK
    int position
    text section
    text heading
    text content
    vector embedding
    tsvector content_tsv
  }
  ASSISTANT_INTERACTION {
    uuid id PK
    uuid case_id
    text user_id
    text task
    text question
    text prompt_system
    text prompt_user
    char64 prompt_hash
    uuid_array source_chunk_ids
    text_array source_refs
    text model_version
    text answer
    boolean dont_know
    boolean injection_flagged
    int tokens_used
    timestamptz at
  }
```

## Key constraints

| Table | Constraint | Purpose | Requirement |
|---|---|---|---|
| `payment` | `UNIQUE (idempotency_key)` | No duplicate processing | FR-INT-03 |
| `screening_decision` | `UNIQUE (payment_id)`; `CHECK` that a Hold has reasons and a Pass has none | One decision per payment. A decision searches every current list at once, so the versions used are stored as `list_versions` (e.g. `{OFAC_SDN#3,UN_CONSOLIDATED#118}`) instead of one foreign key. Re-screening after a list update (US-03) creates alerts, not new decisions | FR-INT-03, FR-SCR-04 |
| `decision_rule_hit` | Primary key `(decision_id, position)`; `CHECK` on the rule name; same immutability trigger | The behaviour rules that fired for a decision (US-18), and the anomaly model's hit (`ANOMALY`, V13) with its score and top reasons, with an analyst-facing `detail` that never holds a name or account. `screening_decision.monitoring_version` stores the rule file used (`rules-v1`; `none` before V12 or when the rules could not run) | FR-MON-01..03 |
| `screening_decision`, `decision_evidence` | Trigger refuses `UPDATE`/`DELETE`/`TRUNCATE` | A decision is a record of what happened. `matched_tokens` holds tokens of the screened name, so the retention job (ADR-0005) will need its own way past this trigger; planned with US-24 | FR-SCR-04, NFR-PRIV |
| `case` | `UNIQUE (decision_id)` | One case per Hold | FR-CAS-01 |
| `approval` | `CHECK (checker is null or checker <> maker)`; checker, result, comment and time set together or not at all; trigger lets a pending approval be decided once, then refuses any change or delete | Four-eyes backed by the database too (the domain is the primary check) | FR-CAS-04 |
| `case_action` | Comment required (not blank, at most 2000 characters); trigger refuses `UPDATE`/`DELETE` | Every clear or escalate keeps its reason | FR-CAS-03, AC-US-14.1 |
| `review_case.version` | Each status change adds 1 and the update checks the old value (optimistic lock) | Two people acting at once can't both win; the loser gets `409 concurrent-change` | FR-CAS-03 |
| `list_version`, `list_version_file`, `list_entry`, `list_alias` | Trigger refuses `UPDATE`/`DELETE` (and `TRUNCATE`); the changeable "current" pointer lives in `list_current` | Versions immutable | FR-LST-02 |
| `review_case` (the `CASE` above; `case` is a reserved word) | One row per Hold decision (`decision_id` unique, AC-US-13.1), or per payment, party and list entry for a re-screening case (`list_version`, `list_entry_ref`, `list_party`; unique; exactly one origin, US-03); risk 0–1; at least one hold reason; no foreign key into `screening` tables (module boundary) | Retention ADR-0005 | FR-CAS-01 |
| `audit_entry` | App role has `INSERT, SELECT` only; trigger refuses `UPDATE`/`DELETE`/`TRUNCATE` even for the owner; `seq` has no gaps; `hash = SHA-256(canonical form)` (see below) | Append-only | FR-AUD-01 |
| `assistant_interaction` | Written in the same transaction as the `AssistantInteracted` event, before the answer is returned; the audit chain then gets an `ASSISTANT_INTERACTION` entry with the prompt's and answer's SHA-256, the corpus sections used and the model version (V17). No foreign key into `cases` (module boundary). Nothing in the app updates or deletes a row | FR-AUD-04, AC-US-20.4 |
| `event_publication` | Spring Modulith keeps each `DecisionMade` event here, in the decision's transaction, until the audit listener has written it; unfinished ones are re-sent on restart | Completed rows can be cleaned up | FR-AUD-01 |
| `list_version` | `UNIQUE (source, sequence)`; the app compares the new checksum with the latest version's | Unchanged file doesn't create a version (a file that changes back to an older content is a new version) | FR-LST-02 |

## Personal data map (summary)

A full `docs/data-map.md` is required (NFR-PRIV-03). Summary:

| Data | Where | Protection |
|---|---|---|
| Names (fake) | `payment`, `decision_evidence.matched_tokens` (never in `audit_entry.payload`, which holds ids, outcome, versions and scores only) | Fake only; not in logs |
| Account numbers (fake) | `payment.*_account_masked` (`TN59 •••• 2345`) and `payment.*_account_enc` (AES-256-GCM, bound to the payment id and party; key outside the database) | Masked everywhere except case detail; never logged (`AccountPrivacyIT`) |
| Analyst identities | `case_action`, `approval`, `audit_entry` | Needed for accountability |
| Assistant prompts | `assistant_interaction` | Only needed fields sent to the LLM; account numbers masked |

The full account number is encrypted by the application (`AccountCipher`, AES-256-GCM, random IV per value) before it reaches PostgreSQL, so a dump or backup shows only ciphertext. The data is fake, but the design is the realistic one.


## Audit chain: what is hashed

Each `audit_entry.hash` is the SHA-256 (as 64 hex characters) of its **canonical form**: these values joined by a newline, in this order:

`prev_hash`, `seq`, `event_type`, `actor`, `at` (ISO-8601 UTC, microseconds), `list_version`, `rule_version`, `model_version`, `payload` (the JSON text exactly as stored).

Text values have `\` written as `\\` and newlines as `\n`, so one value can't pass for two. The first entry's `prev_hash` is 64 zeros. Code: `AuditEntry.canonicalForm()`.

The verifier (`POST /api/v1/audit/verify`, and nightly) reports the first broken entry and why:

| Problem | Meaning |
|---|---|
| `CONTENT_CHANGED` | The stored hash doesn't match the entry's values: a value was edited |
| `LINK_BROKEN` | The entry's `prev_hash` isn't the previous entry's hash: an entry was edited and re-hashed, or replaced |
| `GAP` | A `seq` number is missing: an entry was deleted |

Limit: deleting the **last** entries, or rewriting the whole chain, leaves a chain that still checks out. The answer is the ADR-0009 hardening: keep the latest hash (`lastHash` in the verifier answer) somewhere outside the database. Not built yet (KNOWN_LIMITATIONS).

## Retention

Defined in [ADR-0005](../adr/ADR-0005-data-retention.md): closed test cases and their payments deleted after N days (default 90, recommendation); audit entries are never deleted, but personal fields inside them are replaced by a pseudonymous ID before storage so deletion elsewhere doesn't break the chain.

## Elasticsearch index

- Index per list version: `list-entries-v{sequence}`; alias `list-entries-current` points to the latest.
- Fields: `entry_id`, `version`, `names` (text with ICU analyser + phonetic sub-field), `tokens` (keyword), `dob`, `nationality`.
- Old indices kept while any decision might be replayed against them (recommendation: keep the last 30 versions in ES; older ones are rebuilt from PostgreSQL on demand for replay).

## Redis keys

| Key | Type | TTL | Use |
|---|---|---|---|
| `vel:{customerId}` | sorted set (score = epoch ms, member = paymentId:amount) | 25 h | Velocity and structuring windows |
| `ctry:{customerId}` | set | none (rebuilt from DB) | Countries already paid to |
| `rl:assistant:{userId}` | token bucket | 1 min | Assistant rate limit |
| `tok:assistant:{userId}:{date}` | counter | 24 h | Daily token cap |
