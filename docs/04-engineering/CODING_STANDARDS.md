# Coding standards

Machines enforce style so reviews can focus on logic. Every rule below is checked in the pipeline unless marked *(review)*.

## Java (backend)

### Formatting and style
- **Spotless** (auto-format, Google Java Format or Palantir style; recommendation: Palantir) and **Checkstyle**. The build fails on violations.
- Java 21 features welcome: records, sealed types, pattern matching `switch`, `var` for obvious local types.

### Domain modelling
- **Money is `BigDecimal`**, never `double` or `float`. Use `Money(BigDecimal, Currency)`. Rounding mode always explicit.
- **Records for value objects** (`Money`, `PartyName`, `ListVersionId`, `Versions`). Validate in the compact constructor.
- **Sealed types for closed sets of outcomes** (`Decision = Pass | Hold`). Use enums for simple codes (`HoldReason`).
- **No string statuses.** No magic numbers: thresholds and limits come from versioned config.
- **Business logic lives in `domain`**, with no Spring, JPA, Jackson or HTTP imports (ArchUnit rule).
- **Pure functions where it matters:** `DecisionEngine` takes all inputs as parameters, including versions. No `Instant.now()`, `Random` or I/O inside; inject a `Clock` where time is needed.

### Time
- Store all timestamps as `Instant` / `timestamptz` in **UTC**. Convert to local time only in the UI.

### Modules
- Code may only use another module's `api` package or events. Spring Modulith verification + ArchUnit enforce it.
- No cyclic dependencies between modules.

### Persistence
- Database changes **only through Flyway migrations**; a migration is never edited after merge (add a new one).
- No `ddl-auto=update`. JPA entities live in `adapter/out` and are mapped to domain records.

### Errors and nulls
- Return `Optional` instead of `null` from queries. Never return `null` collections.
- Throw domain exceptions (`FourEyesViolation`, `InvalidPayment`) from the domain; map them to HTTP in one `@RestControllerAdvice`. See [ERROR_HANDLING](ERROR_HANDLING.md).

### Logging
- SLF4J with structured key-value fields. **Never log names, account numbers or free payment text.** Log IDs only. See [LOGGING_AND_MONITORING](LOGGING_AND_MONITORING.md).

### Naming
- Classes: nouns (`MatchScorer`); methods: verbs (`score`, `decide`). Tests: `methodOrBehaviour_condition_expectedResult` or `@DisplayName` sentences.
- Packages: `com.rased.<module>.<layer>`.

## TypeScript / Angular (frontend)
- **ESLint** (Angular ESLint rules) + **Prettier**. Strict TypeScript (`"strict": true`).
- Standalone components; one feature folder per screen (`alerts`, `case-detail`, `approvals`, `list-versions`).
- API client **generated from `openapi.yaml`**; no hand-written HTTP calls to the backend.
- Money shown with the backend's string amount; never `parseFloat` for calculations.
- All user-visible text through Angular **i18n** (FR and EN). No hard-coded strings.
- Names rendered with `dir="auto"` and shown in original script next to the Latin form.
- Never bind LLM output with `[innerHTML]`; use text interpolation (escaped). (LLM05)
- Keyboard shortcuts on the case screen (recommendation: `C` clear, `E` escalate, `J/K` next/previous).

## Python (anomaly service)
- **ruff** (lint + format) and **mypy** (types) (recommendation). Pinned dependencies (`requirements.lock` or `uv.lock`).
- Seeded randomness everywhere (`random_state=42`) so training is reproducible.

## SQL
- Lowercase snake_case. Explicit column lists (no `SELECT *` in code). Every foreign key indexed.

## Static analysis gate
- **SonarQube Community Build, "Sonar way" quality gate:** on new code, coverage ≥ 80%, duplication ≤ 3%, no new bugs or vulnerabilities, security hotspots reviewed.
- Badge in the README.

## Commits and reviews
- **Conventional commits:** `feat:`, `fix:`, `docs:`, `test:`, `refactor:`, `chore:`, `ci:` with a scope = module, e.g. `feat(screening): add phonetic matcher`.
- One issue → one branch → one merge request. See [GIT_WORKFLOW](../05-delivery/GIT_WORKFLOW.md).

## AI-assisted code *(review)*
- **Understand every line you commit**, including any line written with AI help. If you can't explain it in an interview, rewrite it or delete it.
