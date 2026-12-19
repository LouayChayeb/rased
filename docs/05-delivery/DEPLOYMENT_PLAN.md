# Deployment plan

Rased has one default deployment (local) and one optional, temporary deployment (Azure demo). Both are created from code: `docker-compose.yml` and Terraform in `infra/`. Nothing is clicked by hand.

## Target 1: local (default, €0)

### Prerequisites
- 16 GB RAM, ~15 GB free disk (free it first).
- Docker Desktop (free for personal use) or Docker Engine in WSL2.
- Ollama installed with the pinned chat and embedding models pulled (or run in a container).

### Steps
```bash
git clone <repo> && cd rased
cp .env.example .env        # fill local-only values; never commit .env
docker compose --profile core --profile ai up -d   # app, ui, postgres, es, kafka, redis, keycloak, anomaly, ollama
docker compose --profile obs up -d                 # optional: otel, prometheus, grafana
./scripts/seed.sh            # fake customers, payments, first list download
```
Open the UI at `http://localhost:4200`, log in with a seeded test user (see `.env.example`).

### Compose profiles (recommendation)
| Profile | Services |
|---|---|
| `core` | app, ui, postgres(+pgvector), elasticsearch, kafka, redis, keycloak, anomaly-svc |
| `ai` | ollama |
| `obs` | otel-collector, prometheus, grafana |
| `quality` | sonarqube (only when running the gate) |

### Smoke test (also used in CI)
1. `/actuator/health/readiness` is UP.
2. A clean payment returns `PASS`.
3. A payment to a seeded listed name returns `HOLD` with `SANCTIONS_MATCH`.
4. Login as analyst succeeds; the alert appears in the queue.

## Target 2: Azure demo (optional, week 6 only)

**Only with Azure for Students credit** ($100, no card, while enrolled). When credit runs out the subscription is disabled, not charged. Never upgrade to pay-as-you-go.

### Resources (Terraform)
| Resource | Notes |
|---|---|
| Resource group `rased-demo` | Everything inside, easy to destroy |
| Azure Container Apps environment | app with redis beside it (same app, shares localhost), ui, elasticsearch (container); anomaly-svc is added when it exists. No Kafka: the demo uses the REST API only, because Kafka's TCP traffic needs a paid virtual network; LLM: Gemini free-tier adapter (an Ollama container is too heavy for the cheapest tier, recommendation) |
| Azure Database for PostgreSQL Flexible Server (smallest burstable tier) | pgvector extension enabled; point-in-time restore available |
| Azure Key Vault | Secrets; read via managed identity |
| Microsoft Entra ID app registration | OIDC login instead of Keycloak |
| Budget alert at **$5** | Email alert |

**Not used:** AKS, Event Hubs/managed Kafka, managed Elasticsearch, custom domain. Use the free `*.azurecontainerapps.io` URL.

### Steps
1. `az login` with the student account; confirm subscription is "Azure for Students".
2. `cd infra/terraform && terraform init && terraform plan -out demo.plan` → review.
3. `terraform apply demo.plan`.
4. Push public images to a free registry (GitHub Container Registry), and set `backend_image` and `ui_image` in `terraform.tfvars`. Create the two database users and assign Entra roles (see `infra/terraform/README.md`).
5. Run the smoke test against the public URL.
6. Seed fake data; **record the demo** (OBS).
7. **`terraform destroy`** the same day. Confirm in the portal that the resource group is gone.

### Rollback
- Container Apps keep previous revisions: switch traffic back to the previous revision.
- Database: point-in-time restore (and the tested restore from NFR-REL-03).
- Since the demo is temporary, the ultimate rollback is `terraform destroy` + redeploy.

## No-cloud alternative
If Azure for Students isn't available: 2-minute demo video + `docker compose up` in the README + Terraform kept in the repo and validated in CI. The README's limits section says the live demo isn't hosted.

## Backups and restore (NFR-REL-03)
Only PostgreSQL needs a backup: Elasticsearch is rebuilt from the list versions in it, and Redis counters refill within a day. Keep `ACCOUNT_ENCRYPTION_KEY` with the backups (separately): without it the full account numbers in a restored database can't be read.

- **Back up:** `infra/postgres/backup.sh` → `backups/rased-<UTC time>.dump` (pg_dump custom format, with the database and its grants) and a `.sha256`. The script reads the file back with `pg_restore --list` before it says it worked. For a nightly copy on a laptop, a cron or Task Scheduler entry that runs it is enough; keep the last 7.
- **Restore:** stop the backend, then `infra/postgres/restore.sh backups/<file>.dump --yes`. It checks the checksum, drops `rased` (closing open connections) and creates it again from the file.
- **Check:** `java -jar backend/target/rased-backend-*.jar verify-audit` (exit 0 = hash chain intact) and `... replay --decision=<id>` for one decision (`IDENTICAL`).
- **Tested restore (TC-40):** the `restore` workflow does all of the above on a real stack monthly and on demand: payments in, backup, database volume deleted, new PostgreSQL, restore, same row count in every table, chain intact, replay identical. Date and result of the last run: `docs/results.md`.
- Azure: rely on Flexible Server automated backups; do one point-in-time restore during the demo week if credit allows.

## Release checklist
- [ ] Pipeline green on the tag
- [ ] `docs/results.md` updated (accuracy, RAG, load)
- [ ] Smoke test passed
- [ ] Audit verifier: chain valid
- [ ] (Azure) budget alert configured; destroy scheduled for the same day
