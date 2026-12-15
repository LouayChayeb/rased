# Azure Container Apps (consumption plan): backend (with Redis beside it), UI and Elasticsearch.
# Kafka is not deployed: the demo uses the REST API only (KAFKA_LISTENER_ENABLED=false),
# because Container Apps needs a paid virtual network for Kafka's TCP traffic.
# Secrets are read from Key Vault through a managed identity; none are in this file.

variable "name" { type = string }
variable "resource_group_name" { type = string }
variable "location" { type = string }
variable "tags" { type = map(string) }
variable "backend_image" { type = string }
variable "ui_image" { type = string }
variable "key_vault_id" { type = string }
variable "secret_ids" { type = map(string) }
variable "db_url" { type = string }
variable "db_user_app" { type = string }
variable "db_user_migrate" { type = string }
variable "oidc_issuer_uri" { type = string }
variable "oidc_audience" { type = string }

resource "azurerm_log_analytics_workspace" "this" {
  name                = "${var.name}-logs"
  resource_group_name = var.resource_group_name
  location            = var.location
  sku                 = "PerGB2018"
  retention_in_days   = 30
  tags                = var.tags
}

resource "azurerm_container_app_environment" "this" {
  name                       = "${var.name}-env"
  resource_group_name        = var.resource_group_name
  location                   = var.location
  log_analytics_workspace_id = azurerm_log_analytics_workspace.this.id
  tags                       = var.tags
}

resource "azurerm_user_assigned_identity" "backend" {
  name                = "${var.name}-backend"
  resource_group_name = var.resource_group_name
  location            = var.location
  tags                = var.tags
}

resource "azurerm_role_assignment" "backend_secrets" {
  scope                = var.key_vault_id
  role_definition_name = "Key Vault Secrets User"
  principal_id         = azurerm_user_assigned_identity.backend.principal_id
}

resource "azurerm_container_app" "elasticsearch" {
  name                         = "${var.name}-es"
  resource_group_name          = var.resource_group_name
  container_app_environment_id = azurerm_container_app_environment.this.id
  revision_mode                = "Single"
  tags                         = var.tags

  template {
    min_replicas = 1
    max_replicas = 1

    container {
      name   = "elasticsearch"
      image  = "docker.elastic.co/elasticsearch/elasticsearch:9.5.6"
      cpu    = 1
      memory = "2Gi"

      env {
        name  = "discovery.type"
        value = "single-node"
      }
      env {
        name  = "xpack.security.enabled"
        value = "false"
      }
      env {
        name  = "ES_JAVA_OPTS"
        value = "-Xms512m -Xmx1g"
      }
    }
  }

  # Reachable only inside the environment, at http://<name>.
  ingress {
    external_enabled = false
    target_port      = 9200
    transport        = "http"
    traffic_weight {
      latest_revision = true
      percentage      = 100
    }
  }
}

resource "azurerm_container_app" "backend" {
  name                         = "${var.name}-api"
  resource_group_name          = var.resource_group_name
  container_app_environment_id = azurerm_container_app_environment.this.id
  revision_mode                = "Single"
  tags                         = var.tags

  identity {
    type         = "UserAssigned"
    identity_ids = [azurerm_user_assigned_identity.backend.id]
  }

  dynamic "secret" {
    for_each = var.secret_ids
    content {
      name                = secret.key
      key_vault_secret_id = secret.value
      identity            = azurerm_user_assigned_identity.backend.id
    }
  }

  template {
    # One instance: the list scheduler and audit check must not run twice.
    min_replicas = 1
    max_replicas = 1

    container {
      name   = "backend"
      image  = var.backend_image
      cpu    = 1
      memory = "2Gi"

      env {
        name  = "DB_URL"
        value = var.db_url
      }
      env {
        name  = "DB_USER_APP"
        value = var.db_user_app
      }
      env {
        name        = "DB_PASSWORD_APP"
        secret_name = "db-password-app"
      }
      env {
        name  = "DB_USER_MIGRATE"
        value = var.db_user_migrate
      }
      env {
        name        = "DB_PASSWORD_MIGRATE"
        secret_name = "db-password-migrate"
      }
      env {
        name        = "ACCOUNT_ENCRYPTION_KEY"
        secret_name = "account-encryption-key"
      }
      env {
        name  = "ES_URL"
        value = "http://${azurerm_container_app.elasticsearch.name}"
      }
      env {
        name  = "OIDC_ISSUER_URI"
        value = var.oidc_issuer_uri
      }
      env {
        name  = "OIDC_AUDIENCE"
        value = var.oidc_audience
      }
      env {
        name  = "KAFKA_LISTENER_ENABLED"
        value = "false"
      }
      env {
        name  = "OUTBOX_RELAY_ENABLED"
        value = "false"
      }
      env {
        name  = "REDIS_URL"
        value = "redis://localhost:6379"
      }
      env {
        # The demo leaves the anomaly service out to stay within the free credit (MODEL_CARD.md).
        name  = "ANOMALY_ENABLED"
        value = "false"
      }
      env {
        name  = "TZ"
        value = "UTC"
      }

      readiness_probe {
        transport = "HTTP"
        port      = 8080
        path      = "/actuator/health/readiness"
      }

      liveness_probe {
        transport     = "HTTP"
        port          = 8080
        path          = "/actuator/health/liveness"
        initial_delay = 60
      }
    }

    container {
      name   = "redis"
      image  = "redis:8.12-alpine"
      cpu    = 0.25
      memory = "0.5Gi"
      args   = ["redis-server", "--maxmemory", "128mb", "--maxmemory-policy", "noeviction"]
    }
  }

  # Redis runs next to the backend in the same app (a sidecar): containers of one app share
  # localhost, so no TCP ingress or virtual network is needed. Its counters live as long as the
  # replica, which is enough for a one-day demo.
  ingress {
    external_enabled = true
    target_port      = 8080
    transport        = "auto"
    traffic_weight {
      latest_revision = true
      percentage      = 100
    }
  }

  depends_on = [azurerm_role_assignment.backend_secrets]
}

resource "azurerm_container_app" "ui" {
  name                         = "${var.name}-ui"
  resource_group_name          = var.resource_group_name
  container_app_environment_id = azurerm_container_app_environment.this.id
  revision_mode                = "Single"
  tags                         = var.tags

  template {
    # Scales to zero when nobody is looking: no cost while idle.
    min_replicas = 0
    max_replicas = 1

    container {
      name   = "ui"
      image  = var.ui_image
      cpu    = 0.25
      memory = "0.5Gi"
    }
  }

  ingress {
    external_enabled = true
    target_port      = 80
    transport        = "auto"
    traffic_weight {
      latest_revision = true
      percentage      = 100
    }
  }
}

output "api_url" { value = "https://${azurerm_container_app.backend.ingress[0].fqdn}" }
output "ui_url" { value = "https://${azurerm_container_app.ui.ingress[0].fqdn}" }
