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
    text body_hash
    text debtor_name
    text debtor_account_masked
    text debtor_account_enc
    text creditor_name
    text creditor_account_masked
    text creditor_account_enc
    text creditor_country
    numeric amount
    char currency
    text remittance_info
    text channel
    text customer_id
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
  SCREENING_DECISION }o--|| LIST_VERSION : "used"
  SCREENING_DECISION {
    uuid id PK
    uuid payment_id FK
    text outcome
    text_array hold_reasons
    uuid list_version_id FK
    text rule_version
    text model_version
    numeric risk_score
    timestamptz decided_at
  }
  DECISION_EVIDENCE {
    uuid id PK
    uuid decision_id FK
    text kind
    uuid list_entry_id
    text_array matched_tokens
    jsonb matcher_scores
    numeric final_score
    jsonb details
  }
  SCREENING_DECISION ||--o| CASE : "creates if Hold"
  CASE ||--o{ CASE_ACTION : has
  CASE ||--o{ APPROVAL : needs
  CASE ||--o| REPORT_DRAFT : has
  CASE {
    uuid id PK
    uuid decision_id FK
    text status
    numeric risk_score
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
    jsonb payload
    text list_version
    text rule_version
    text model_version
    timestamptz at
    text prev_hash
    text hash
  }
  OUTBOX_EVENT {
    uuid id PK
    text aggregate_type
    uuid aggregate_id
    text event_type
    jsonb payload
    timestamptz created_at
    timestamptz published_at
  }
  RAG_DOCUMENT ||--o{ RAG_CHUNK : "split into"
  RAG_DOCUMENT {
    uuid id PK
    text source_path
    text version_checksum
    text access_scope
  }
  RAG_CHUNK {
    uuid id PK
    uuid document_id FK
    text section
    text content
    vector embedding
    tsvector content_tsv
  }
  ASSISTANT_INTERACTION {
    uuid id PK
    uuid case_id
    text user_id
    text question
    text prompt_hash
    uuid_array source_chunk_ids
    text model_version
    text answer
    boolean injection_flagged
    int tokens_used
    timestamptz at
  }
```

## Key constraints

| Table | Constraint | Purpose | Requirement |
|---|---|---|---|
| `payment` | `UNIQUE (idempotency_key)` | No duplicate processing | FR-INT-03 |
| `screening_decision` | `UNIQUE (payment_id, list_version_id)` | One decision per payment per list version (from the guide) | FR-INT-03 |
| `case` | `UNIQUE (decision_id)` | One case per Hold | FR-CAS-01 |
| `approval` | `CHECK (maker <> checker)` | Four-eyes backed by the database too (the domain is the primary check) | FR-CAS-04 |
| `list_version`, `list_version_file`, `list_entry`, `list_alias` | Trigger refuses `UPDATE`/`DELETE` (and `TRUNCATE`); the changeable "current" pointer lives in `list_current` | Versions immutable | FR-LST-02 |
| `audit_entry` | App role has `INSERT, SELECT` only; trigger refuses `UPDATE`/`DELETE` | Append-only | FR-AUD-01 |
| `list_version` | `UNIQUE (source, sequence)`; the app compares the new checksum with the latest version's | Unchanged file doesn't create a version (a file that changes back to an older content is a new version) | FR-LST-02 |

## Personal data map (summary)

A full `docs/data-map.md` is required (NFR-PRIV-03). Summary:

| Data | Where | Protection |
|---|---|---|
| Names (fake) | `payment`, `audit_entry.payload` | Fake only; not in logs |
| Account numbers (fake) | `payment.*_account_enc` encrypted; `*_masked` for display | Masked everywhere except case detail; never logged |
| Analyst identities | `case_action`, `approval`, `audit_entry` | Needed for accountability |
| Assistant prompts | `assistant_interaction` | Only needed fields sent to the LLM; account numbers masked |

Encryption of the full account number at column level is a recommendation (pgcrypto or application-side), since data is fake but the design should be realistic.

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
