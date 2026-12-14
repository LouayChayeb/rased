# Optional Azure demo (week 6, ADR-0012). Not applied before then.
# Everything lives in one resource group so that `terraform destroy` removes all of it.

data "azurerm_client_config" "current" {}

resource "random_string" "suffix" {
  length  = 5
  upper   = false
  special = false
}

resource "azurerm_resource_group" "demo" {
  name     = var.name
  location = var.location
  tags     = var.tags
}

module "budget" {
  source            = "./modules/budget"
  resource_group_id = azurerm_resource_group.demo.id
  name              = "${var.name}-budget"
  amount            = var.budget_amount
  start_date        = var.budget_start_date
  alert_email       = var.alert_email
}

module "entra_app" {
  source       = "./modules/entra_app"
  display_name = var.name
}

module "postgres" {
  source              = "./modules/postgres"
  name                = "${var.name}-pg-${random_string.suffix.result}"
  resource_group_name = azurerm_resource_group.demo.name
  location            = azurerm_resource_group.demo.location
  tags                = var.tags
}

module "key_vault" {
  source              = "./modules/key_vault"
  name                = "${replace(var.name, "-", "")}kv${random_string.suffix.result}"
  resource_group_name = azurerm_resource_group.demo.name
  location            = azurerm_resource_group.demo.location
  tenant_id           = data.azurerm_client_config.current.tenant_id
  deployer_object_id  = data.azurerm_client_config.current.object_id
  tags                = var.tags

  secrets = {
    "db-password-app"        = module.postgres.app_password
    "db-password-migrate"    = module.postgres.migrate_password
    "account-encryption-key" = random_bytes.account_key.base64
  }
}

# 32 random bytes for AES-256 (US-17). Made once and kept in the vault.
resource "random_bytes" "account_key" {
  length = 32
}

module "container_apps" {
  source              = "./modules/container_apps"
  name                = var.name
  resource_group_name = azurerm_resource_group.demo.name
  location            = azurerm_resource_group.demo.location
  tags                = var.tags

  backend_image = var.backend_image
  ui_image      = var.ui_image

  key_vault_id = module.key_vault.id
  secret_ids   = module.key_vault.secret_ids

  db_url          = module.postgres.jdbc_url
  db_user_app     = module.postgres.app_user
  db_user_migrate = module.postgres.migrate_user
  oidc_issuer_uri = "https://login.microsoftonline.com/${data.azurerm_client_config.current.tenant_id}/v2.0"
  oidc_audience   = module.entra_app.client_id
}

# The UI's address is only known once its container app exists, so the sign-in
# redirect is added to the app registration afterwards.
resource "azuread_application_redirect_uris" "ui" {
  application_id = module.entra_app.application_id
  type           = "SPA"
  redirect_uris = [
    "${module.container_apps.ui_url}/en/",
    "${module.container_apps.ui_url}/fr/",
  ]
}
