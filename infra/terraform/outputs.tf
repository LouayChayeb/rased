output "ui_url" {
  description = "Public address of the UI."
  value       = module.container_apps.ui_url
}

output "api_url" {
  description = "Public address of the backend API (smoke test target)."
  value       = module.container_apps.api_url
}

output "postgres_host" {
  description = "PostgreSQL server name, for the one-off role setup (see README)."
  value       = module.postgres.fqdn
}

output "key_vault_name" {
  value = module.key_vault.name
}

output "entra_client_id" {
  description = "Client id of the app registration; the UI's OIDC config uses it."
  value       = module.entra_app.client_id
}
