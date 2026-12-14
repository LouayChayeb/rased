# Component design

This document describes the inside of each module: its packages, its main classes, and the public interface other modules may use. Class names marked *(recommendation)* are suggestions; the names `NameNormalizer` and `Assistant` come from the guides.

## Package layout (every module)

```
com.rased.<module>
├── api/          ← published interface: what other modules may call (Spring Modulith "named interface")
├── domain/       ← records, sealed types, pure business logic. No Spring, no JPA, no HTTP.
├── application/  ← use-case services that orchestrate domain + ports; transactions live here
├── port/         ← interfaces the domain needs (e.g. CandidateSearch, CounterStore)
└── adapter/
    ├── in/       ← REST controllers, Kafka listeners, schedulers
    └── out/      ← JPA repositories, Elasticsearch, Redis, HTTP clients
```

This is the **hexagonal** layout: the domain is in the middle; adapters plug in around it through ports (interfaces). Rule enforced by ArchUnit: `domain` depends on nothing outside `domain` and `shared`. See [ADR-0002](../adr/ADR-0002-hexagonal-domain.md).

## Shared value types (`com.rased.shared`)

```java
public record Money(BigDecimal amount, Currency currency) {
  public Money {
    Objects.requireNonNull(amount); Objects.requireNonNull(currency);
    if (amount.signum() < 0) throw new IllegalArgumentException("negative amount");
    amount = amount.setScale(currency.getDefaultFractionDigits(), RoundingMode.UNNECESSARY);
  }
}
public record PartyName(String original, Script script) {}        // original text as received
public record ListVersionId(String source, long sequence) {}       // e.g. ("OFAC_SDN", 42)
public record Versions(ListVersionId list, String ruleVersion, String modelVersion) {}
```

Money is always `BigDecimal`, never `double` (0.1 + 0.2 ≠ 0.3 in floating point). TND has 3 decimal places; `Currency.getDefaultFractionDigits()` handles it.

## intake

| Class | Kind | Job |
|---|---|---|
| `PaymentController` | adapter/in | `POST /api/v1/payments`; reads `Idempotency-Key` header |
| `PaymentKafkaListener` | adapter/in | Consumes `payments.incoming`; key = idempotency key |
| `IntakeService` | application | Validate → store → call `ScreeningApi.screen()` → return decision; dedupe by key |
| `Payment` | domain record | ISO 20022-style fields: debtor, creditor, accounts, `Money`, remittance info, channel, `createdAt` (UTC) |
| `PaymentValidator` | domain | Required fields, positive amount, known ISO 4217 currency |

**Idempotency:** a unique constraint on `payment.idempotency_key`. On conflict, the stored decision is returned. Same key + different body hash → `409`.

Implemented (US-05, US-07): `PaymentController` maps the JSON to a `PaymentDraft`; `PaymentValidator` (domain) lists every problem at once and builds the `Payment`. `IntakeService` inserts with `on conflict (idempotency_key) do nothing`; when the key is taken it compares `Payment.bodyHash()` (SHA-256 over the fields in a fixed order, so JSON spacing or "4900" vs "4900.000" don't matter) and either returns the stored decision or throws `IdempotencyKeyReusedException`. `ScreeningApi.screen` is idempotent per payment too (`on conflict (payment_id) do nothing`, then read back), so two concurrent requests with one key still give one decision and identical answers. `IntakeProblemHandler` writes RFC 9457 problem details; `CorrelationIdFilter` (root package, applies to every request) sets `X-Correlation-Id` and the log context.

Implemented (US-06): `PaymentKafkaListener` reads `payments.incoming` (key = idempotency key, falling back to `idempotencyKey` in the body) and calls the same `IntakeService`. Unreadable, invalid or key-reused messages go to the DLQ with an error-code header; any other exception is retried by `DefaultErrorHandler` (exponential back-off, 1 s to 30 s, no limit). `JdbcDecisionStore.save` writes the `outbox_event` row in the decision's transaction; `OutboxRelay` (screening, `adapter/out`) publishes pending rows every 500 ms with `for update skip locked` and exports `rased.outbox.pending`.

## lists

| Class | Kind | Job |
|---|---|---|
| `ListRefreshScheduler` | adapter/in | Daily cron (03:00 UTC, recommendation) + admin endpoint |
| `ListDownloader` | adapter/out | HTTP download from configured source URLs, with timeouts |
| `OfacSdnParser`, `UnConsolidatedParser` | domain | XML/CSV → `ListEntry(name, aliases, dob, nationality, type)` |
| `ListVersionService` | application | Checksum, compare with latest, store new immutable version, diff added/removed |
| `ListIndexer` | adapter/out | Bulk index into ES index `list-entries-<source>-v{n}`, check the count, then move aliases `list-entries-<source>-current` and `list-entries-current` in one request (implemented as `ElasticsearchListIndex`) |

**Public API:** `ListsApi.currentVersion()`, `ListsApi.entriesAdded(versionId)`. Event: `ListVersionPublished(versionId, previous, added)`, published in the transaction that makes the version current; `added` holds only names the previous version didn't have (`ListDiff`), and is empty for a list's first version.

## screening

| Class | Kind | Job |
|---|---|---|
| `NameNormalizer` | domain | NFKC → ICU Arabic-Latin → lowercase, strip accents/titles → mark connectors → token set |
| `CandidateSearch` | port | Find candidate entries for a normalised name in a given list version |
| `EsCandidateSearch` | adapter/out | Elasticsearch fuzzy + phonetic query on the version's index |
| `MatchScorer` | domain | Exact alias, token-set, Jaro-Winkler per token, phonetic → combined score; DOB/nationality adjust |
| `DecisionEngine` | domain | Combines name hits, rule hits and anomaly score into `Decision` |
| `ScreeningService` | application | Orchestrates, applies timeouts and circuit breakers, catches failure → `Hold(SCREENING_UNAVAILABLE)` |

```java
public sealed interface Decision permits Pass, Hold {}
public record Pass(Evidence evidence, Versions versions) implements Decision {}
public record Hold(List<HoldReason> reasons, Evidence evidence, Versions versions) implements Decision {}

public enum HoldReason { SANCTIONS_MATCH, VELOCITY, STRUCTURING, NEW_HIGH_RISK_COUNTRY,
                         ANOMALY, LIST_UPDATE_MATCH, SCREENING_UNAVAILABLE }

public record Evidence(List<NameHit> nameHits, List<RuleHit> ruleHits, Optional<AnomalyResult> anomaly) {}
public record NameHit(String listEntryId, Set<String> matchedTokens,
                      Map<Matcher, BigDecimal> matcherScores, BigDecimal finalScore) {}
```

A `sealed` interface lists all allowed variants, so a `switch` over `Decision` must handle both `Pass` and `Hold`; the compiler checks it.

**Pure function:** `DecisionEngine.decide(payment, candidates, ruleHits, anomaly, versions)` uses no clock, no randomness and no I/O, so replay gives the same answer.

**Name normalisation steps** (with an example):

| Step | "Dr. محمد بن علي" | "BEN ALI, Muhammad" |
|---|---|---|
| 1. NFKC | same | same |
| 2. ICU Arabic→Latin | "Dr. mhmd bn ʿly" (raw) | – |
| 3. Lowercase, strip accents, punctuation, titles | "mhmd bn ly" | "ben ali muhammad" |
| 4. Connectors marked (ben/bin/ibn → `BIN`) | {mhmd, BIN, ly} | {BIN, ali, muhammad} |
| 5. Token set, order ignored | – | – |

Raw transliteration of unvowelled Arabic ("mhmd") will not equal "muhammad" letter by letter; the phonetic matcher and a small table of common given-name variants (recommendation: Mohamed/Muhammad/Mohammed/Mhamed, Ali/Aly) close that gap. Exact numbers come from the labelled set, not from guessing.

Implemented (US-08): `NameNormalizer` (in `com.rased.shared.name`, because both `lists` for indexing and `screening` for matching need the exact same normalisation, and putting it in `screening` would create a module cycle) returns a `NormalizedName` (sorted token set). `SpellingKey` reduces each token to its consonant skeleton ("Mohamed", "Muhammad" and "mhmd" all give `mhmd`); the Arabic ayn becomes "a" and ta marbuta is dropped before transliteration. Known cost: different names can share a key (Mohamed/Mahmoud, Hassan/Hussein), so the scorer must combine it with Jaro-Winkler on the full token.

Implemented (US-09): `MatchScorer.score(Party, Candidate)` returns a `NameHit`. It compares the party with every name of the candidate (primary and aliases) and keeps the best. Per name: `EXACT_ALIAS` (same tokens, any order) gives 1; otherwise the score is the weighted sum of `TOKEN_SET`, `JARO_WINKLER` and `PHONETIC`, with weights, threshold and penalties in `ScoringRules`, loaded from `screening/thresholds.yaml` (its `version` is the rule version stored with a decision). Secondary checks only lower the score, and only when both sides give a value: birth years more than `birth-year-tolerance` apart subtract `birth-year-penalty`; nationalities with nothing in common subtract `nationality-penalty`. Each one is kept as an `Adjustment` in the hit. Scores are `BigDecimal` with four decimals, and the hit test compares the rounded score, so a replay gives the same answer on any machine.

Implemented (US-10): `ScreeningService` (the `ScreeningApi` other modules call) asks `ListsApi.currentVersions()` for the current version of each list and the exact index holding it, searches those indices for each party (`ElasticsearchCandidateSearch`: exact tokens, spelling keys, fuzzy name words; up to 20 candidates), scores them with `MatchScorer`, and lets `DecisionEngine` decide. The decision keeps every hit plus the three closest non-hits per party as evidence. No list published, or any exception before the decision, gives `Hold(SCREENING_UNAVAILABLE)` with risk 1. `JdbcDecisionStore` writes `screening_decision` and `decision_evidence` in one transaction. List nationalities are turned into ISO codes (`CountryCodes`) before comparing; unknown spellings are ignored rather than counted as different.

## monitoring

| Class | Kind | Job |
|---|---|---|
| `RuleEngine` | domain | Evaluates rules for a payment given counter snapshots; returns `RuleHit`s with rule version |
| `VelocityRule`, `StructuringRule`, `NewHighRiskCountryRule` | domain | One class per rule; parameters from versioned config |
| `CounterStore` | port | `incrementAndGet(customerId, window)`, `sumInWindow`, `countriesSeen` |
| `RedisCounterStore` | adapter/out | Sorted sets per customer keyed by timestamp for sliding windows |
| `AnomalyClient` | port | `score(features) → AnomalyResult(score, topReasons, modelVersion)` |
| `HttpAnomalyClient` | adapter/out | Calls Python service with 50 ms timeout (recommendation) |

**Rule versions:** rule parameters live in `rules/rules-vN.yaml` in Git; the version string is the file's version + checksum.

**Anomaly service (`ml/`):** Python, FastAPI (recommendation), a tree model such as Isolation Forest or gradient boosting (recommendation), SHAP-style feature contributions for top reasons, model file versioned, drift metric exported to Prometheus.

## cases

| Class | Kind | Job |
|---|---|---|
| `CaseService` | application | Create case on `Hold` (from the `DecisionMade` event, via `HoldListener`); alert queue; `act` (clear/escalate) and `decide` (approve/reject), each in one transaction that also publishes `CaseActionTaken` / `ApprovalDecided` for the audit log |
| `ReviewCase`, `CaseStatus` | domain | The case record, its statuses and its status machine (`act`, `afterApproval`; refuses invalid transitions). `case` is reserved in Java and SQL. An action is risky if it escalates, or clears a case with risk at or above `rased.cases.high-risk-threshold` |
| `CaseDetailService` | application | The case screen (US-16): the case and its history, the payment from `intake::api` (`PaymentLookup`), the decision and evidence from `screening::api`, and each name in Latin letters (`NameNormalizer.latin`) |
| `ListUpdateRescreen` | application | US-03: on `ListVersionPublished` with new names, scores every counterparty seen in `RESCREEN_WINDOW` (from `PaymentLookup.partiesSeenSince`) against only those names (`ScreeningApi.matchNewNames`) and opens a `LIST_UPDATE_MATCH` case on its latest payment |
| `CaseAction` | domain | Clear/escalate kinds; a comment is required (at most 2000 characters) |
| `Approval` | domain | Four-eyes: `decide(checker, ...)` throws `FourEyesViolationException` if checker == maker, and refuses a second decision |
| `CaseController`, `ApprovalController` | adapter/in | REST for the Angular app |
| `MaskingSerializer` | adapter/in | Masks account numbers except in case-detail view |
| `LabelExporter` | application | Exports analyst decisions as labelled pairs |

## assistant

| Class | Kind | Job |
|---|---|---|
| `Assistant` | port | `complete(prompt) → completion` (the one LLM interface) |
| `OllamaAssistant`, `GeminiAssistant` | adapter/out | Local (default) and cloud adapters; chosen by config |
| `Embedder` | port | `embed(text)`; Ollama embedding model |
| `HybridRetriever` | application | Permission filter → keyword + vector search → merge → re-rank |
| `PromptBuilder` | domain | Fixed instructions + chunks + payment fields inside a marked DATA block |
| `CitationGuard` | domain | Checks every sentence cites a retrieved chunk, else "I don't know" |
| `InjectionDetector` | domain | Flags instruction-like text in payment fields |
| `RateLimiter` | adapter/out | Redis token bucket per user |
| `CorpusIngestor` | application | Chunks documents from the reviewed `corpus/` folder in Git, with checksum per version |

The assistant has **read-only** access: it depends on `CasesApi` query methods only. ArchUnit forbids it from calling any command method.

## audit

| Class | Kind | Job |
|---|---|---|
| `AuditEntry` | domain | One link: `hash = SHA-256(canonicalForm)`, and the canonical form starts with the previous hash (DATA_MODEL "Audit chain") |
| `ChainCheck` | domain | Checks entries in order; first problem is `CONTENT_CHANGED`, `LINK_BROKEN` or `GAP` |
| `AuditLog` | application | Turns events into entries (ids, outcome, versions, scores; no names) |
| `JdbcAuditStore` | adapter/out | `append`: takes the advisory lock, reads the last entry, inserts the next |
| `DecisionAuditListener` | adapter/in | `@ApplicationModuleListener` for `DecisionMade`: runs after the decision commits, in its own transaction; Spring Modulith re-sends the event if it fails |
| `ChainVerifier` | application | Walks the chain in pages of 1,000, recomputes hashes, reports the first broken entry |
| `AuditVerifyController`, `NightlyChainCheck` | adapter/in | `POST /api/v1/audit/verify`; nightly run (`AUDIT_VERIFY_CRON`) that sets gauge `rased.audit.chain.valid` |
| `ReplayCommand` | adapter/in | CLI (`rased replay --decision <id>`) and admin endpoint |
| `ReplayService` | application | Loads stored inputs + versions, calls `DecisionEngine` with historical list index and rule file, compares |

**Serialising appends:** to keep a single chain, appends take a PostgreSQL advisory lock (recommendation). At 100 payments/s this is fine; measure it in the load test.

## Module interaction rules (enforced)

| From → To | Allowed |
|---|---|
| intake → screening | `ScreeningApi.screen()` |
| screening → lists | `ListsApi` (read) |
| screening → monitoring | `MonitoringApi.evaluate()` |
| cases ← screening | event `PaymentScreened` only |
| assistant → cases | `CasesApi` queries only |
| audit ← everyone | events only |
| anything → another module's `domain`/`adapter` | **forbidden** (build fails) |
