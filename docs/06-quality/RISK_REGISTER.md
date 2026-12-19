# Risk register

Likelihood (L) and impact (I) on a 1–3 scale; score = L × I. Review weekly at the end of each week.

| ID | Risk | L | I | Score | Mitigation | Owner | Trigger to act |
|---|---|:-:|:-:|:-:|---|---|---|
| R-01 | **Schedule slip:** six weeks is tight for one person | 3 | 3 | 9 | Weekly shippable increments; cut features, never tests/docs; cut anomaly model first (ADR-0011) | Louay | Week's exit criteria not met by Friday |
| R-02 | **Laptop resources:** 16 GB can't run full stack + Ollama + SonarQube | 2 | 2 | 4 | Memory caps; compose profiles; run SonarQube and Ollama only when needed | Louay | Swapping / OOM kills |
| R-03 | **Screening accuracy below target** (recall < 98% or precision < 50%) | 2 | 3 | 6 | Normaliser + combined matchers + variant table; tune from curve; publish honest numbers | Louay | Accuracy job fails for > 2 days |
| R-04 | **Local LLM too weak** for faithfulness ≥ 0.9 | 2 | 2 | 4 | Better retrieval and re-rank; stricter CitationGuard; larger open model; Gemini free tier; publish per-model results. **Happened 2026-12-19:** llama3.2:3b scored 0.82 to 0.88; acted with a stricter CitationGuard (hold-reason check) and a larger open model, llama3.1:8b (0.925). Per-model results in `docs/results.md` | Louay | rag-eval below bar after week 5 day 3 |
| R-05 | **Unexpected cloud cost** | 1 | 3 | 3 | Student credit only, no card anywhere; $5 budget alert; destroy same day; no AKS/managed Kafka/ES | Louay | Any charge or budget alert |
| R-06 | **Azure for Students / Azure AI unavailable** | 2 | 1 | 2 | No-cloud alternative (video + compose); design independent of Azure OpenAI (ADR-0004) | Louay | Day-1 access test fails |
| R-07 | **GitLab free compute minutes run out** (~400/month) | 2 | 2 | 4 | Heavy jobs on self-hosted runner; `rules: changes`; check usage after week 1 | Louay | > 50% used by mid-month |
| R-08 | **Sanctions source URL or format changes** | 2 | 2 | 4 | Configurable URLs; parser tests with sample files; failure keeps previous version + alert | Louay | Download or parse job fails |
| R-09 | **Licence/terms issue with a data source** (e.g. OpenSanctions) | 1 | 2 | 2 | Use official OFAC + UN only; read terms before automating | Louay | Before adding any new source |
| R-10 | **Fail-closed holds too many payments** when the anomaly service flaps | 2 | 2 | 4 | Tight timeouts, circuit breaker, alert on fail-closed rate; re-screen action; option to revisit via new ADR | Louay | Fail-closed rate > 1% in load test |
| R-11 | **Audit chain lock limits throughput** at 100/s | 2 | 2 | 4 | Measure in k6; keep lock short; batch appends if needed (new ADR) | Louay | p95 > 200 ms with audit as top span |
| R-12 | **Prompt injection succeeds** | 2 | 3 | 6 | DATA blocks; no tools; injection set in CI; detector | Louay | Any injection test failure |
| R-13 | **Personal-data leak into logs** | 2 | 3 | 6 | Log-scanning test; IDs-only logging rule; masking | Louay | Log scan finds a pattern |
| R-14 | **Code not understood** (AI-assisted lines the author can't explain) | 2 | 3 | 6 | Rule: understand every line; self-review next day; rewrite what can't be explained | Louay | Can't explain a random file in a mock interview |
| R-15 | **Anomaly model doesn't beat rules** | 2 | 1 | 2 | Accept and document honestly; disable model; keep evaluation as evidence | Louay | Evaluation report |
| R-16 | **Arabic transliteration edge cases** (unvowelled names, chains) | 3 | 2 | 6 | Phonetic matcher + variant table; property tests; analyst feedback loop into labelled set | Louay | Recall misses concentrated on Arabic-script inputs |
| R-17 | **Scope creep** (PEPs, adverse media, EU list…) | 2 | 2 | 4 | Out-of-scope list; ideas go to a "later" issue label | Louay | New feature not in the PRD |
| R-18 | **Data loss** of local database | 1 | 2 | 2 | Nightly dump; one tested restore; everything else rebuilds from Git | Louay | Restore test fails |

## Top risks (score ≥ 6)
R-01, R-03, R-12, R-13, R-14, R-16. Each has an automated check or a weekly review point.
