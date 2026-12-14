# Non-functional requirements

Non-functional requirements say **how well** the software must work. They follow **ISO/IEC 25010:2023**, the international standard for software product quality, which has 9 characteristics. The 2023 edition renamed usability to *interaction capability*, portability to *flexibility*, and added *safety*.

The numeric targets are recommendations from the quality guide for a portfolio project, not official industry numbers. Real banks set their own.

## ISO 25010 targets

| ID | Characteristic | What it means for Rased | Target | How it is proven |
|---|---|---|---|---|
| NFR-FUN-01 | Functional suitability | Catches the right payments | Screening **recall ≥ 98%** and **precision ≥ 50%** on the labelled set of ≥ 1,000 name pairs; every rule has a test | Accuracy job in CI fails if recall drops (TC-14) |
| NFR-PERF-01 | Performance efficiency | Doesn't slow payments down | SLO: **p95 < 200 ms at 100 payments/s** | k6 load test, report published (TC-38) |
| NFR-COMP-01 | Compatibility | Speaks bank formats | OpenAPI spec; ISO 20022-style fields; contract tests | Contract tests in CI (TC-05) |
| NFR-INT-01 | Interaction capability | Amira works fast | Alert review in **≤ 3 clicks**; keyboard shortcuts; **axe: 0 serious issues** | Playwright + axe (TC-27) |
| NFR-REL-01 | Reliability | No payment lost or screened twice | Idempotent processing; outbox for events; crash tests | TC-07, TC-31 |
| NFR-REL-02 | Reliability | Decisions reproducible | Replay of any past decision gives the same result | TC-28, TC-35 |
| NFR-REL-03 | Reliability | Data can be recovered | Backups with **one tested restore** | TC-40 |
| NFR-SEC-01 | Security | No known holes | **0 high findings** in dependency, container (Trivy) and web (OWASP ZAP) scans; SBOM produced | Security stage in CI (TC-39) |
| NFR-SEC-02 | Security | Web app meets a recognised bar | OWASP ASVS checklist completed for the web app | Checklist in repo |
| NFR-SEC-03 | Security | No secrets in Git | Secrets only in env files ignored by Git (local) or Azure Key Vault | Secret scan in CI (TC-39) |
| NFR-MAINT-01 | Maintainability | Cheap to change | SonarQube "Sonar way" gate: **coverage ≥ 80%, duplication ≤ 3% on new code** | Quality gate in CI |
| NFR-MAINT-02 | Maintainability | Tests really check things | **PIT mutation score ≥ 70%** on the domain modules | PIT job |
| NFR-MAINT-03 | Maintainability | Module boundaries hold | ArchUnit / Spring Modulith tests pass | TC-41 |
| NFR-FLEX-01 | Flexibility | Runs anywhere | `docker compose up` starts everything with seeded fake data | TC-42 |
| NFR-FLEX-02 | Flexibility | Cloud is reproducible | Terraform for Azure; `terraform validate` passes in CI | CI job |
| NFR-FLEX-03 | Flexibility | Scales out | Application instances are stateless | Design review |
| NFR-SAFE-01 | Safety | Fails safe | If screening can't run, **100% of payments held**, never passed | TC-13, TC-30 |

## Data protection, AI, ML and operations

| ID | Area | Target | How it is proven |
|---|---|---|---|
| NFR-PRIV-01 | Personal data | No personal data in application logs, only IDs | Log-scanning test fails on account-number patterns (TC-29, TC-34) |
| NFR-PRIV-02 | Personal data | Fake data only; masked account numbers | Seed generator; masking tests |
| NFR-PRIV-03 | Personal data | Written retention rule; data map page | ADR-0005; `docs/data-map.md` |
| NFR-AI-01 | AI quality | Ragas golden set (50 questions): **faithfulness ≥ 0.9**; no drop in faithfulness, answer relevancy, context precision or context recall between versions | RAG evaluation job blocks the change (TC-21) |
| NFR-AI-02 | AI security | Injection test set: 100% flagged, 0 state changes; OWASP LLM Top 10 (2025) mitigations in place | TC-25, TC-33 |
| NFR-ML-01 | ML quality | Model kept only if it adds catches over plain rules on labelled scenarios; top reasons shown; drift tracked; model card written | Evaluation report in `ml/` (TC-20) |
| NFR-OBS-01 | Observability | OpenTelemetry traces intake → screening → cases; Grafana dashboards with alerts/hour, review time, queue lag; alert when the SLO is at risk | Dashboard screenshot; alert rule test |
| NFR-TIME-01 | Correctness | All timestamps stored in UTC, shown in local time | Unit tests |
| NFR-COST-01 | Cost | €0 spent; no payment card anywhere | Budget alert at $5 if Azure is used |
| NFR-DOC-01 | Documentation | README with pitch, video, results table, C4 diagrams, 8–12 ADRs, limits section | Definition of Done |

## Terms

- **Recall:** of all real cases, how many got an alert. **Precision:** of all alerts, how many were real.
- **SLO (service level objective):** a promised number, such as "95% of payments screened in under 200 ms".
- **Mutation testing (PIT):** the tool makes small deliberate bugs; a good test suite notices them.
- **Ragas metrics:** *faithfulness* (share of claims supported by retrieved text), *answer relevancy* (does it answer the question), *context precision* (useful chunks ranked first), *context recall* (did retrieval find everything needed).
