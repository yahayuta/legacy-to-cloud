output "url" {
  value = "http://${aws_lb.this.dns_name}"
}

output "db_endpoint" {
  value = aws_db_instance.this.endpoint
}

output "db_secret_arn" {
  description = "Secrets Manager secret that holds the database password"
  value       = aws_db_instance.this.master_user_secret[0].secret_arn
}

output "ecr_repository_url" {
  value = aws_ecr_repository.app.repository_url
}
