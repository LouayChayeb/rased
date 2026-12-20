# Data map (NFR-PRIV-03, ADR-0005)

Where personal data lives in Rased, who can see it, and how long it stays. **All of it is fake** (seeded generator, load tests, demo traffic); the sanctions lists are public data. The design is the one a real deployment would need.

"Personal data" here: names, account numbers, customer ids, birth years, nationalities, free text an analyst writes, and the analysts' own user names.

## Stores

| Store | What personal data | Protection | Who can read it | Kept |
|---|---|---|---|---|
| PostgreSQL `payment` | Debtor and creditor names, country, customer id, birth year, nationality; account numbers masked (`TN59 •••• 2345`) and encrypted (`*_account_enc`, AES-256-GCM, key `ACCOUNT_ENCRYPTION_KEY` outside the database) | Full account number only decrypted for the case detail screen; never logged (`AccountPrivacyIT`) | Analysts and supervisors through the API | Until retention (see below) |
| `screening_decision`, `decision_evidence` | No payment names: evidence stores the **list** side (matched list name, entry ref, scores) | Immutable (triggers) | Analysts, supervisors, replay | Same as the payment |
| `review_case`, `case_action`, `approval` | Analyst and supervisor user names; free-text comments (may mention a customer) | Comments stored as written; the audit chain keeps only their SHA-256 | Analysts and supervisors | Same as the payment |
| `case_report_draft` | Free text written by an analyst (may contain names) | – | Analysts and supervisors | Same as the case |
| `assistant_interaction` | The prompt sent to the model (case facts: names, masked accounts, countries) and its answer | Only the fields the explanation needs; accounts masked; prompt hash in the audit chain | Not exposed by the API; database only | Same as the case |
| `audit_entry` | Ids, outcome, versions, scores, the actor's user name, SHA-256 of comments and prompts. **No names or accounts** | Append-only, hash-chained; app role can only insert and read | Admins (Audit Trail) | Forever |
| `outbox_event` → Kafka `screening.decisions` | Decision event: ids, outcome, reasons, versions, evidence (list side). No payment names or accounts | Kafka bound to 127.0.0.1 | Services that consume decisions | Kafka broker default (7 days); outbox rows kept |
| Redis `rased:mon:{hash}:*` | Per customer: payment ids, amounts, creditor countries for the behaviour rules. The key is a **hash** of the customer id, not the id | Not reachable from outside the machine | The backend | Expire after the longest rule window |
| Elasticsearch list indices | Only list data (public sanctions entries) | Bound to 127.0.0.1 | The backend | One index per list version |
| Anomaly service | Seven numbers per payment (amount features, counts, night, new country). No names or ids | Stateless; drift window in memory | The backend | Not stored |
| LLM (Ollama local; Gemini only if `GEMINI_API_KEY` is set) | The same prompt as `assistant_interaction` | Ollama runs on the machine; Gemini sends the prompt to Google (fake data only, free tier) | – | Ollama: not stored; Gemini: Google's terms |
| Application logs | Ids only: no names, accounts, remittance text, prompts or answers | Log-scanning test (`AccountPrivacyIT`, TC-29) | Whoever reads container logs | Container log rotation |
| Traces and metrics (`obs` profile) | Ids in span attributes at most; no request bodies or query strings (collector drops them) | Collector `attributes/no-personal-data` processor | Anyone on the machine (Grafana read-only) | Prometheus 7 days, Jaeger in memory |
| Backups (`backups/*.dump`) | Everything in PostgreSQL, account numbers still encrypted | Git-ignored; keep the key separately | Whoever holds the file | Last 7 recommended |
| Keycloak | Test users (analyst1, supervisor1, admin1...) | Dev mode, 127.0.0.1 only | Keycloak admin | Volume lifetime |

## Retention

ADR-0005 sets 90 days after a case is closed for payments, decisions, cases and assistant interactions, and forever for the audit chain and list versions. **The nightly deletion job is not built yet** (KNOWN_LIMITATIONS): today nothing is deleted. Because the audit chain holds no names or accounts, the job can delete payments later without breaking the chain; replay of a deleted payment is then no longer possible.

## Checks that keep this true

- `AccountPrivacyIT`: no account number or IBAN-shaped text in any log line while payments go through every screen.
- `AccountCipher` tests: encryption bound to payment and party; wrong key fails.
- The audit payload is built from ids, outcome, versions and scores only (`DecisionAuditListener`, `CaseAuditListener`, `AssistantAuditListener`); there is no test for it yet.
- `security.yml`: no secrets in the repo (gitleaks in `ci.yml`), dependency and image scans.
