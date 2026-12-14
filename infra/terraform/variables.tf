variable "location" {
  description = "Azure region. Pick one that Azure for Students allows for your account."
  type        = string
  default     = "francecentral"
}

variable "name" {
  description = "Prefix for every resource name. Key Vault and PostgreSQL names must be unique in all of Azure, so a random suffix is added to them."
  type        = string
  default     = "rased-demo"

  validation {
    condition     = can(regex("^[a-z][a-z0-9-]{2,14}$", var.name))
    error_message = "Use 3 to 15 lowercase letters, digits or dashes, starting with a letter."
  }
}

variable "alert_email" {
  description = "Where the budget alert is sent."
  type        = string
}

variable "budget_amount" {
  description = "Monthly budget in the subscription's currency (USD for Azure for Students). An email is sent at 50% and 100%."
  type        = number
  default     = 5
}

variable "budget_start_date" {
  description = "First day of the month the budget starts, for example 2027-06-01T00:00:00Z."
  type        = string

  validation {
    condition     = can(regex("^\\d{4}-\\d{2}-01T00:00:00Z$", var.budget_start_date))
    error_message = "Must be the first day of a month, written like 2027-06-01T00:00:00Z."
  }
}

variable "backend_image" {
  description = "Backend container image (public, so no registry credentials are needed)."
  type        = string
  default     = "ghcr.io/louaychayeb/rased-backend:latest"
}

variable "ui_image" {
  description = "UI container image (public)."
  type        = string
  default     = "ghcr.io/louaychayeb/rased-ui:latest"
}

variable "tags" {
  description = "Tags on every resource, to find them in the portal."
  type        = map(string)
  default = {
    project = "rased"
    purpose = "temporary-demo"
  }
}
