variable "name" {
  description = "Prefix for every resource"
  type        = string
  default     = "orders-modern"
}

variable "region" {
  type    = string
  default = "ap-northeast-1"
}

variable "vpc_cidr" {
  type    = string
  default = "10.20.0.0/16"
}

variable "image_tag" {
  description = "Tag of the orders-modern image in ECR"
  type        = string
  default     = "1.0.0"
}

variable "db_instance_class" {
  type    = string
  default = "db.t4g.micro"
}

variable "onprem_cidr" {
  description = "Address range of the on-premises network, allowed to reach the database during data migration (empty: none)"
  type        = string
  default     = ""
}
