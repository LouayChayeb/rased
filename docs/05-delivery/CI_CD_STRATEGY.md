# CI/CD strategy

**CI** (continuous integration) runs checks on every change. **CD** (continuous delivery) packages and deploys it. Here: GitLab CI, defined in `.gitlab-ci.yml`.

## Pipeline stages (from the guides)

**lint → test → accuracy and RAG evaluation → security scans → build → deploy → smoke test**

```mermaid
flowchart LR
  A[lint<br/>Spotless, Checkstyle,<br/>ESLint, Prettier,<br/>commitlint, terraform fmt/validate] --> B[test<br/>unit, property, architecture,<br/>integration Testcontainers,<br/>contract, Playwright + axe,<br/>SonarQube gate]
  B --> C[evaluate<br/>accuracy set<br/>RAG golden set<br/>injection set]
  C --> D[security<br/>Trivy fs, deps,<br/>gitleaks, SBOM]
  D --> E[build<br/>images: app, ui, anomaly]
  E --> F[deploy<br/>local stack or<br/>optional Azure]
  F --> G[smoke test<br/>+ ZAP baseline]
```

## Jobs and gates

| Stage | Job | Runner | Gate (fails the pipeline) |
|---|---|---|---|
| lint | `java-format`, `checkstyle` | shared | Any violation |
| lint | `ui-lint` (ESLint, Prettier) | shared | Any violation |
| lint | `commitlint` | shared | MR title not conventional |
| lint | `terraform` (`fmt -check`, `validate`; `tflint` recommendation). On GitHub: the `Terraform (format, validate)` job in `ci.yml` | shared | Invalid |
| test | `unit` (JUnit, jqwik, ArchUnit) | shared | Any failure |
| test | `integration` (Testcontainers) | **self-hosted** | Any failure (incl. fail-closed, idempotency, audit tamper, log scan) |
| test | `contract` | shared | Drift from `openapi.yaml` |
| test | `e2e` (Playwright + axe) | GitHub-hosted (`.github/workflows/e2e.yml`) | Failure or any serious axe issue |
| test | `sonar` | self-hosted (SonarQube on laptop) | Coverage < 80% or duplication > 3% on new code, new bugs/vulns |
| evaluate | `accuracy` | **self-hosted** | Recall < 98% or precision < 50% |
| evaluate | `rag-eval` (Ragas, judge on Ollama) | GitHub-hosted (`.github/workflows/rag-eval.yml`, 10 shards in parallel, CPU only) | Faithfulness < 0.9, any metric below `eval/rag/baseline.json` minus its tolerance, an unanswerable question answered, or a forbidden section retrieved |
| evaluate | `injection-set` | self-hosted | Any injection not flagged, any state change |
| security | `deps-scan`, `trivy-fs`, `gitleaks`, `sbom` | shared | Any high/critical; any secret |
| build | `image-app`, `image-ui`, `image-anomaly` + `trivy-image` | shared | High/critical in image |
| deploy | `deploy-local` (compose on runner) / `deploy-azure` (manual, optional) | self-hosted | Deploy error |
| smoke | `smoke` (health, one Pass, one Hold, login) + `zap-baseline` | self-hosted | Any failure; ZAP high |

**Nightly schedule:** PIT mutation (≥ 70% domain), full ZAP scan, full accuracy + RAG eval, k6 `steady` (weekly).

## When jobs run (to save compute minutes)

| Trigger | Jobs |
|---|---|
| Every push to an MR | lint, unit, contract, security (fast) |
| MR touching `screening/` or labelled set | + accuracy |
| MR touching `assistant/`, `corpus/`, prompts or model config | + rag-eval, injection-set |
| MR touching `ui/` | + e2e |
| Merge to `main` | everything up to smoke |
| Tag `v0.x.0` | everything + k6 + PIT, results attached to the release |

Use `rules: changes:` in `.gitlab-ci.yml`. Heavy jobs are tagged `self-hosted` so they run on the laptop runner, not the ~400 free monthly minutes. Check GitLab's usage page after the first week.

## Artefacts
- Test reports (JUnit XML), coverage, accuracy curve JSON, Ragas results, SBOM, k6 summary, ZAP report: kept 30 days; release ones attached to the tag.
- `docs/results.md` is updated from these artefacts at each weekly tag (by hand or by a script, recommendation).

## Deployment (CD)
- **Default target:** the local stack on the self-hosted runner (proves the deploy + smoke steps).
- **Optional Azure (week 6):** `deploy-azure` is a **manual** job: `terraform apply` with the student subscription, push images, smoke test. A paired manual `destroy-azure` job runs `terraform destroy`. Never scheduled.

## Rules
- Never skip, disable or mark a failing job "allowed to fail" to get green.
- Pipeline definition changes go through an MR like code.
- Secrets only in masked, protected GitLab CI/CD variables.
