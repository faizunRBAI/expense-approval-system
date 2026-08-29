output "public_ip" {
  description = "Elastic IP of the application host — stable across instance restarts."
  value       = aws_eip.app.public_ip
}

output "instance_id" {
  description = "EC2 instance id of the application host."
  value       = aws_instance.app.id
}

output "app_url" {
  description = "Base URL of the deployed application."
  value       = "http://${aws_eip.app.public_ip}"
}

output "health_url" {
  description = "Health endpoint used by the verify stage."
  value       = "http://${aws_eip.app.public_ip}/actuator/health"
}

output "security_group_id" {
  description = "Security group protecting the application host."
  value       = aws_security_group.app.id
}

output "iam_role_arn" {
  description = "IAM role assumed by the application host."
  value       = aws_iam_role.app.arn
}
