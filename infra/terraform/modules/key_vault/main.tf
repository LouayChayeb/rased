# Key Vault holds every secret the backend needs. Access uses Azure roles (RBAC):
# the person running Terraform can write secrets; the app's managed identity can only read them.

variable "name" { type = string }
variable "resource_group_name" { type = string }
variable "location" { type = string }
variable "tenant_id" { type = string }
variable "deployer_object_id" { type = string }
variable "tags" { type = map(string) }

variable "secrets" {
  type      = map(string)
  sensitive = true
}

resource "azurerm_key_vault" "this" {
  name                       = var.name
  resource_group_name        = var.resource_group_name
  location                   = var.location
  tenant_id                  = var.tenant_id
  sku_name                   = "standard"
  rbac_authorization_enabled = true
  soft_delete_retention_days = 7
  # Off so that `terraform destroy` can delete the vault for good the same day.
  purge_protection_enabled = false
  tags                     = var.tags
}

resource "azurerm_role_assignment" "deployer" {
  scope                = azurerm_key_vault.this.id
  role_definition_name = "Key Vault Secrets Officer"
  principal_id         = var.deployer_object_id
}

resource "azurerm_key_vault_secret" "this" {
  for_each     = nonsensitive(toset(keys(var.secrets)))
  name         = each.key
  value        = var.secrets[each.key]
  key_vault_id = azurerm_key_vault.this.id

  depends_on = [azurerm_role_assignment.deployer]
}

output "id" { value = azurerm_key_vault.this.id }
output "name" { value = azurerm_key_vault.this.name }

output "secret_ids" {
  description = "Secret name to versionless id, so the app always reads the latest value."
  value       = { for k, s in azurerm_key_vault_secret.this : k => s.versionless_id }
}
