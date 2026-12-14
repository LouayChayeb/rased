terraform {
  required_version = ">= 1.9"

  # Exact versions: the lock file is not committed, so these pins keep every run on the same providers.
  required_providers {
    azurerm = {
      source  = "hashicorp/azurerm"
      version = "5.16.0"
    }
    azuread = {
      source  = "hashicorp/azuread"
      version = "3.10.0"
    }
    random = {
      source  = "hashicorp/random"
      version = "3.9.1"
    }
  }

  # State stays in a local file (gitignored). It holds generated passwords, so never commit it.
  # The demo lives for one day and is destroyed, so a remote state backend isn't worth its cost.
}

provider "azurerm" {
  # The subscription comes from `az login` or the ARM_SUBSCRIPTION_ID environment variable.
  features {
    key_vault {
      # Lets `terraform destroy` remove the vault completely, so nothing is left behind.
      purge_soft_delete_on_destroy = true
    }
    resource_group {
      prevent_deletion_if_contains_resources = false
    }
  }
}

provider "azuread" {}
