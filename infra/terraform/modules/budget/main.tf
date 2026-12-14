# Budget alert (ADR-0012): an email at 50% and 100% of the amount, and when the
# forecast says the month will go over. Azure for Students stops at the credit limit
# instead of charging, but the alert is the early warning to destroy the demo.

variable "resource_group_id" { type = string }
variable "name" { type = string }
variable "amount" { type = number }
variable "start_date" { type = string }
variable "alert_email" { type = string }

resource "azurerm_consumption_budget_resource_group" "this" {
  name              = var.name
  resource_group_id = var.resource_group_id
  amount            = var.amount
  time_grain        = "Monthly"

  time_period {
    start_date = var.start_date
  }

  notification {
    enabled        = true
    operator       = "GreaterThanOrEqualTo"
    threshold      = 50
    threshold_type = "Actual"
    contact_emails = [var.alert_email]
  }

  notification {
    enabled        = true
    operator       = "GreaterThanOrEqualTo"
    threshold      = 100
    threshold_type = "Actual"
    contact_emails = [var.alert_email]
  }

  notification {
    enabled        = true
    operator       = "GreaterThanOrEqualTo"
    threshold      = 100
    threshold_type = "Forecasted"
    contact_emails = [var.alert_email]
  }
}
