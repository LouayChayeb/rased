# ADR-0012: Zero-cost hosting: local first, optional Azure student demo

- **Status:** Accepted
- **Date:** 2026-12-14
- **Related requirements:** NFR-COST-01, NFR-FLEX-01, NFR-FLEX-02

## Context
The project must cost €0, but the job market asks for Azure and Terraform. A live demo is the only cost risk. The quality guide planned an Azure deploy in week 3; the newer zero-cost checklist moves it to an optional step in week 6.

## Decision
- **Local is the default:** `docker compose up` on a 16 GB laptop (Docker Desktop for personal use, or Docker in WSL2) with memory caps.
- **Terraform for Azure is written and validated** (`terraform validate`, `fmt`, optional `plan`) in CI from week 3, but **not applied** until week 6.
- **Optional live demo** (week 6) only with **Azure for Students** credit ($100, no card, while enrolled): Container Apps + small Azure Database for PostgreSQL + Key Vault + Entra ID. **No AKS, no managed Kafka or Elasticsearch.** Budget alert at **$5**. Record the demo, then `terraform destroy`.
- **No-cloud alternative:** 2-minute video + `docker compose up` instructions + validated Terraform; the README's limits section says the live demo isn't hosted.
- **Never:** add a card anywhere, leave resources running, buy a domain, or use Oracle Always Free (needs a real card).
- CI: GitLab.com Free (≈400 compute minutes/month) + a self-hosted runner on the laptop for heavy jobs.

## Alternatives considered
| Option | Why not |
|---|---|
| Always-on cloud deployment | Cost |
| AKS / managed Kafka / managed Elasticsearch | Cost and complexity |
| Oracle Always Free | Requires a credit card |

## Consequences
- The "deploy" and "smoke test" pipeline stages run against the local stack (or the temporary Azure demo).
- Terraform must be kept valid even though it rarely runs.

## How we'll know it was right
€0 spent; budget alert never fires; `docker compose up` works on a clean machine (TC-42).
