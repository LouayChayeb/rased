# Task breakdown

Tasks are small enough for one merge request each (½–1 day). IDs: `T-<week>.<n>`. Each task names the story it serves. Estimates are in ideal days and are a recommendation; adjust after week 1 with real velocity.

## Week 0: foundations (2 days)

| ID | Task | Story | Est |
|---|---|---|---|
| T-0.1 | Read FATF R.6, 10, 16, 20; write summary notes into `corpus/` | US-20 | 0.5 |
| T-0.2 | Test Azure AI access; record outcome in ADR-0004 | – | 0.1 |
| T-0.3 | Create GitLab project, protected `main`, MR template with DoD, issue templates, labels | – | 0.2 |
| T-0.4 | Spring Boot + Spring Modulith skeleton with seven empty modules + ArchUnit tests | – | 0.3 |
| T-0.5 | Spotless, Checkstyle, Angular skeleton with ESLint/Prettier | – | 0.2 |
| T-0.6 | `.gitlab-ci.yml` (lint → test → build), SonarQube gate, self-hosted runner registered | – | 0.4 |
| T-0.7 | `docker compose` with PostgreSQL+pgvector, Flyway baseline, memory caps, profiles | – | 0.3 |

## Week 1: lists + normaliser + accuracy

| ID | Task | Story | Est |
|---|---|---|---|
| T-1.1 | `ListDownloader` + checksum + `list_version` table (Flyway) | US-01 | 1 |
| T-1.2 | OFAC SDN parser with sample-file tests | US-01 | 0.5 |
| T-1.3 | UN consolidated parser with sample-file tests | US-01 | 0.5 |
| T-1.4 | Elasticsearch index per version + alias switch | US-02 | 0.5 |
| T-1.5 | List-versions admin endpoint (UI screen in week 3) | US-04 | 0.25 |
| T-1.6 | `NameNormalizer` (NFKC, ICU, titles, connectors, token set) + unit tests | US-08 | 1 |
| T-1.7 | jqwik property tests for normaliser | US-08 | 0.5 |
| T-1.8 | Labelled set ≥ 1,000 pairs (generator + curated Arabic variants + Tunisian/Gulf non-matches) | US-12 | 1 |
| T-1.9 | Accuracy CI job, precision/recall curve, `docs/results.md` v1 | US-12 | 0.5 |

## Week 2: intake + decisions + audit

| ID | Task | Story | Est |
|---|---|---|---|
| T-2.1 | `openapi.yaml` v1 for payments; generated contract tests | US-05 | 0.5 |
| T-2.2 | `PaymentController`, validator, problem-details handler | US-05 | 0.5 |
| T-2.3 | Idempotency (unique key, body hash, 409) | US-07 | 0.5 |
| T-2.4 | Kafka KRaft in compose; listener + DLQ | US-06 | 0.5 |
| T-2.5 | `MatchScorer` (alias, token set, Jaro-Winkler, phonetic) + DOB/nationality | US-09 | 1 |
| T-2.6 | `Decision` sealed type, `DecisionEngine`, evidence + versions persisted | US-10 | 0.5 |
| T-2.7 | Resilience4j timeouts/circuit breakers → fail closed; Testcontainers test stopping ES | US-11 | 0.5 |
| T-2.8 | Outbox table + relay to `screening.decisions` | US-06 | 0.5 |
| T-2.9 | `audit_entry` hash chain, DB permissions, verifier + tamper test | US-24 | 1 |

## Week 3: cases + auth + UI

| ID | Task | Story | Est |
|---|---|---|---|
| T-3.1 | Keycloak realm (roles, test users) in compose; Spring Security resource server; Angular OIDC login | US-26 | 0.5 |
| T-3.2 | `Case` aggregate + state machine; create on Hold event | US-13 | 0.5 |
| T-3.3 | Alert queue API + Angular screen (sorted, paged, shortcuts) | US-13 | 1 |
| T-3.4 | Case detail screen: evidence table, original script + Latin, `dir="auto"` | US-16 | 0.5 |
| T-3.5 | Clear/escalate with comment; audit | US-14 | 0.5 |
| T-3.6 | Four-eyes in `Approval`, approvals API + screen, DB check constraint | US-15 | 0.5 |
| T-3.7 | Angular i18n FR/EN | US-16 | 0.5 |
| T-3.8 | Masking serializer + log-scanning test | US-17 | 0.25 |
| T-3.9 | Re-screen on `ListVersionPublished` | US-03 | 0.5 |
| T-3.10 | Playwright E2E (review flow, four-eyes, Arabic RTL) + axe | US-13, US-15, US-16 | 0.5 |
| T-3.11 | Terraform modules for Azure (Container Apps, PostgreSQL, Key Vault, budget); `terraform validate` in CI | – | 0.5 |
| T-3.12 | List-versions admin screen | US-04 | 0.25 |

## Week 4: monitoring + anomaly + replay

| ID | Task | Story | Est |
|---|---|---|---|
| T-4.1 | Redis `CounterStore` (sorted sets, sliding windows) | US-18 | 0.5 |
| T-4.2 | Velocity, structuring, high-risk-country rules + versioned `rules-vN.yaml` | US-18 | 1 |
| T-4.3 | Seeded fake-data generator with injected scenarios | US-19 | 0.5 |
| T-4.4 | Python anomaly service: train, explain (top reasons), `/score`, model version | US-19 | 1 |
| T-4.5 | Rules-vs-model evaluation report, drift metric, model card | US-19 | 0.5 |
| T-4.6 | `ReplayService` + CLI + admin endpoint; replay with historical list index | US-25 | 1 |
| T-4.7 | Label export from analyst decisions | US-12 | 0.25 |

## Week 5: assistant

| ID | Task | Story | Est |
|---|---|---|---|
| T-5.1 | `Assistant` port; Ollama adapter; Gemini adapter; config switch | US-20 | 0.5 |
| T-5.2 | Corpus ingestion (chunk by section, embeddings in pgvector, checksum) | US-20 | 0.5 |
| T-5.3 | Hybrid retriever + permission filter + re-rank | US-20, US-22 | 1 |
| T-5.4 | Prompt builder with DATA blocks; CitationGuard; "I don't know" | US-20, US-23 | 0.5 |
| T-5.5 | Explain + draft-report endpoints and UI panel (escaped output) | US-20, US-21 | 0.5 |
| T-5.6 | Rate limit + token caps (Redis) | US-22 | 0.25 |
| T-5.7 | Golden set (50 Qs) + Ragas CI job + baseline | US-20 | 1 |
| T-5.8 | Injection test set + detector | US-23 | 0.5 |
| T-5.9 | Assistant interaction audit logging | US-20 | 0.25 |

## Week 6: prove and present

| ID | Task | Story | Est |
|---|---|---|---|
| T-6.1 | k6 scenarios (steady, spike, es-down, kafka); run; publish | US-27 | 1 |
| T-6.2 | OpenTelemetry agent + collector; Grafana dashboards; SLO alert | US-27 | 1 |
| T-6.3 | PIT mutation run; raise to ≥ 70% | – | 0.5 |
| T-6.4 | ZAP baseline, Trivy, SBOM in pipeline; fix highs | – | 0.5 |
| T-6.5 | Backup + one tested restore | – | 0.25 |
| T-6.6 | README (pitch, results table, C4, limits), `docs/results.md`, data map, ASVS checklist | US-28 | 1 |
| T-6.7 | Demo video (OBS, 2 minutes) | US-28 | 0.5 |
| T-6.8 | Optional: Azure deploy with student credit → smoke test → record → `terraform destroy` | US-28 | 0.5 |
