# Azure Database for PostgreSQL Flexible Server, smallest burstable size.
# Public access limited to Azure services (no virtual network: a VNet adds cost and
# complexity for a one-day demo). TLS is required by default.

variable "name" { type = string }
variable "resource_group_name" { type = string }
variable "location" { type = string }
variable "tags" { type = map(string) }

resource "random_password" "admin" {
  length  = 32
  special = false
}

resource "random_password" "app" {
  length  = 32
  special = false
}

resource "random_password" "migrate" {
  length  = 32
  special = false
}

resource "azurerm_postgresql_flexible_server" "this" {
  name                          = var.name
  resource_group_name           = var.resource_group_name
  location                      = var.location
  version                       = "17"
  sku_name                      = "B_Standard_B1ms"
  storage_mb                    = 32768
  backup_retention_days         = 7
  public_network_access_enabled = true
  administrator_login           = "rased_admin"
  administrator_password        = random_password.admin.result
  tags                          = var.tags

  # Azure may move the server to another zone during maintenance; don't fight it.
  lifecycle {
    ignore_changes = [zone]
  }
}

resource "azurerm_postgresql_flexible_server_database" "rased" {
  name      = "rased"
  server_id = azurerm_postgresql_flexible_server.this.id
  charset   = "UTF8"
  collation = "en_US.utf8"
}

# pgvector must be allow-listed before `create extension vector` works.
resource "azurerm_postgresql_flexible_server_configuration" "extensions" {
  name      = "azure.extensions"
  server_id = azurerm_postgresql_flexible_server.this.id
  value     = "VECTOR"
}

# 0.0.0.0 is Azure's special rule for "other Azure services", which includes Container Apps.
resource "azurerm_postgresql_flexible_server_firewall_rule" "azure" {
  name             = "allow-azure-services"
  server_id        = azurerm_postgresql_flexible_server.this.id
  start_ip_address = "0.0.0.0"
  end_ip_address   = "0.0.0.0"
}

output "fqdn" { value = azurerm_postgresql_flexible_server.this.fqdn }
output "jdbc_url" { value = "jdbc:postgresql://${azurerm_postgresql_flexible_server.this.fqdn}:5432/rased?sslmode=require" }
output "app_user" { value = "rased_app" }
output "migrate_user" { value = "rased_migrate" }

output "app_password" {
  value     = random_password.app.result
  sensitive = true
}

output "migrate_password" {
  value     = random_password.migrate.result
  sensitive = true
}
