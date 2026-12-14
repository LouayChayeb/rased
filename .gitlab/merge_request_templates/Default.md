<!-- Title: a conventional commit, e.g. feat(cases): enforce four-eyes rule in domain (US-15) -->

## What and why

Closes #

## How it was tested

## Definition of Done
<!-- From docs/06-quality/DEFINITION_OF_DONE.md. Tick what applies; strike out what doesn't. -->


#### Code
- [ ] Linked to an issue; MR title is a conventional commit with a scope (e.g. `feat(cases): …`)
- [ ] I understand every line, including AI-assisted ones, and could explain it in an interview
- [ ] Business logic is in `domain`, free of Spring and database code
- [ ] Money uses `BigDecimal` / `Money`; timestamps in UTC
- [ ] No module boundary violations (architecture tests pass)
- [ ] Database changes only via a new Flyway migration (no edits to merged ones)
- [ ] No secrets, no real personal data; no names or account numbers in logs

#### Tests
- [ ] Acceptance criteria for the story pass, each with a test (IDs in the MR description)
- [ ] Unit tests for new domain logic; integration tests (Testcontainers) for infrastructure behaviour
- [ ] Bug fixes start with a failing test
- [ ] No test skipped, disabled or quarantined to get green

#### Quality gates (pipeline green)
- [ ] Format and lint (Spotless, Checkstyle, ESLint, Prettier)
- [ ] SonarQube gate: coverage ≥ 80% and duplication ≤ 3% on new code; no new bugs/vulnerabilities
- [ ] Security scans: 0 high/critical; no secrets found
- [ ] If screening changed: accuracy job passes (recall ≥ 98%, precision ≥ 50%)
- [ ] If assistant, prompts, corpus or model changed: Ragas metrics not lower; faithfulness ≥ 0.9; injection set passes
- [ ] If UI changed: Playwright + axe pass (0 serious issues); FR and EN texts present

#### Documentation
- [ ] OpenAPI updated if the API changed
- [ ] ADR added or updated if a major choice was made or changed
- [ ] Requirement/story/test IDs still consistent (02-requirements, TEST_PLAN)
- [ ] `docs/results.md` updated if a measured number changed
- [ ] README updated if setup or usage changed

