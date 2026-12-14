# Azure demo (Terraform)

Code for the **optional, temporary** Azure demo in week 6 ([ADR-0012](../../docs/adr/ADR-0012-zero-cost-hosting.md), [DEPLOYMENT_PLAN](../../docs/05-delivery/DEPLOYMENT_PLAN.md)). Until then it is only checked in CI (`terraform fmt -check` and `terraform validate`), never applied. Validating costs nothing and needs no Azure account.

## What it creates

Everything goes in one resource group, so one `terraform destroy` removes it all.

| Module | Creates |
|---|---|
| `budget` | Monthly budget (default 5) with emails at 50%, 100% and when the forecast goes over |
| `entra_app` | Microsoft Entra ID app registration with the roles analyst, supervisor, admin and channel (replaces Keycloak) |
| `postgres` | PostgreSQL Flexible Server 17, smallest burstable size (B1ms), database `rased`, pgvector allowed, TLS required |
| `key_vault` | Key Vault with the database passwords and the account encryption key, read through Azure roles |
| `container_apps` | Container Apps environment with the backend (and Redis next to it), the UI and Elasticsearch; logs in Log Analytics |

Not created, on purpose: Kafka (the demo uses the REST API only), a managed Redis (Redis runs beside the backend), AKS, a virtual network, a custom domain.

## Check it locally

```bash
cd infra/terraform
terraform fmt -check -recursive
terraform init -backend=false
terraform validate
```

## Week 6 only: deploy, record, destroy

Only with **Azure for Students** credit. Never with a card.

1. `az login` and check the subscription is "Azure for Students": `az account show`.
2. `cp terraform.tfvars.example terraform.tfvars` and fill in your email and the budget's start month.
3. `terraform init && terraform plan -out demo.plan`, read the plan, then `terraform apply demo.plan`.
4. Create the two database users once, as the admin (password in the state: `terraform state show module.postgres.random_password.admin`). Run `infra/postgres/init/01-roles.sh`'s SQL with `psql "host=$(terraform output -raw postgres_host) dbname=rased user=rased_admin sslmode=require"`, using the passwords from the Key Vault.
5. In Entra ID > Enterprise applications, assign the demo users to their roles.
6. Run the smoke test against `terraform output api_url`, record the demo.
7. **`terraform destroy` the same day**, then check in the portal that the resource group is gone.

The state file stays on your machine and holds generated passwords: it is gitignored, never commit it.
