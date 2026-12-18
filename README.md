# TicketPulse
Flash-Sale Ticketing & Async Payment Platform (Multi-level Dev + DevOps/SRE Project).

## Tech Stack
- **order-service:** Java 21, Spring Boot 3, PostgreSQL, Redis
- **ticket-worker:** Go, RabbitMQ, MinIO
- **web-ui:** React, TypeScript, Vite
- **Infra & Ops:** Docker Compose → GitHub Actions → Kubernetes (k3d) + Helm + ArgoCD + Terraform → Prometheus/Grafana/Loki/Tempo + k6
