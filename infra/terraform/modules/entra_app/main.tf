# Microsoft Entra ID app registration: replaces Keycloak for the Azure demo.
# The same four roles as the Keycloak realm (SECURITY_DESIGN.md). Entra puts the
# assigned roles in the token's "roles" claim.

variable "display_name" { type = string }

locals {
  roles = {
    analyst    = { description = "Reviews alerts and proposes decisions", members = ["User"] }
    supervisor = { description = "Approves or rejects proposals (four-eyes)", members = ["User"] }
    admin      = { description = "Sees list versions and audit checks", members = ["User"] }
    channel    = { description = "Payment channel that submits payments", members = ["Application"] }
  }
}

resource "random_uuid" "role" {
  for_each = local.roles
}

resource "azuread_application" "this" {
  display_name     = var.display_name
  sign_in_audience = "AzureADMyOrg"

  api {
    requested_access_token_version = 2
  }

  dynamic "app_role" {
    for_each = local.roles
    content {
      allowed_member_types = app_role.value.members
      description          = app_role.value.description
      display_name         = app_role.key
      enabled              = true
      id                   = random_uuid.role[app_role.key].result
      value                = app_role.key
    }
  }

  # Redirect addresses are added from the root module once the UI exists.
  lifecycle {
    ignore_changes = [single_page_application]
  }
}

resource "azuread_application_identifier_uri" "this" {
  application_id = azuread_application.this.id
  identifier_uri = "api://${azuread_application.this.client_id}"
}

output "application_id" { value = azuread_application.this.id }
output "client_id" { value = azuread_application.this.client_id }
