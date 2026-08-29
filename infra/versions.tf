terraform {
  required_version = ">= 1.6.0"

  required_providers {
    aws = {
      source  = "hashicorp/aws"
      version = "~> 5.70"
    }
  }

  # Backend configuration is supplied at init time via -backend-config flags
  # (bucket / key / region come from platform-managed secrets).
  backend "s3" {}
}
