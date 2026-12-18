COMPOSE := docker compose -f deploy/docker-compose/docker-compose.yml

.PHONY: infra-up infra-down infra-ps infra-logs infra-reset

infra-up: ## Start local infrastructure in the background
	$(COMPOSE) up -d

infra-down: ## Stop local infrastructure (keeps volumes)
	$(COMPOSE) down

infra-ps: ## Show container status
	$(COMPOSE) ps -a

infra-logs: ## Follow logs of all services
	$(COMPOSE) logs -f --tail=100

infra-reset: ## Wipe volumes and start fresh (re-runs init.sql)
	$(COMPOSE) down -v && $(COMPOSE) up -d
