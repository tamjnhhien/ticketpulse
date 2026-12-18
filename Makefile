COMPOSE := docker compose -f deploy/docker-compose/docker-compose.yml

.PHONY: infra-up infra-down infra-ps infra-logs infra-reset app-up app-down app-logs

infra-up: ## Start local infrastructure in the background
	$(COMPOSE) up -d

infra-down: ## Stop everything, app services included (keeps volumes)
	$(COMPOSE) --profile app down

infra-ps: ## Show container status
	$(COMPOSE) --profile app ps -a

infra-logs: ## Follow logs of all services
	$(COMPOSE) logs -f --tail=100

infra-reset: ## Wipe volumes and start fresh infrastructure (re-runs init.sql)
	$(COMPOSE) --profile app down -v && $(COMPOSE) up -d

app-up: ## Build and start application services on top of the infrastructure
	$(COMPOSE) --profile app up -d --build

app-down: ## Stop application services only
	$(COMPOSE) --profile app stop order-service ticket-worker web-ui

app-logs: ## Follow application service logs
	$(COMPOSE) --profile app logs -f --tail=200 order-service ticket-worker web-ui
