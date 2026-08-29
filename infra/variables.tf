variable "project_name" {
  description = "Branch-scoped project name used as the resource prefix."
  type        = string
}

variable "aws_region" {
  description = "AWS region for all resources."
  type        = string
  default     = "us-east-1"
}

variable "ssh_public_key" {
  description = "Public half of the platform-managed SSH keypair."
  type        = string
}

variable "instance_type" {
  description = "EC2 instance type hosting the application and database containers."
  type        = string
  default     = "t3.small"
}

variable "root_volume_size" {
  description = "Size of the root EBS volume in GiB."
  type        = number
  default     = 30
}

variable "app_port" {
  description = "Port the application container publishes on the host."
  type        = number
  default     = 8080
}

variable "ssh_ingress_cidr" {
  description = "CIDR allowed to reach SSH. Narrow this to your office range for production."
  type        = string
  default     = "0.0.0.0/0"
}

variable "tags" {
  description = "Additional tags applied to every resource."
  type        = map(string)
  default     = {}
}
