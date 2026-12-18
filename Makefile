COMPOSE := docker compose -f deploy/docker-compose/docker-compose.yml

# Local settings (ports, EXTRA_CA_CERT for a TLS-inspecting proxy). Optional.
-include deploy/docker-compose/.env

SERVICES := order-service ticket-worker web-ui

# Toolchain containers: run as the current user so build output in the repo stays user-owned,
# and share host caches between runs. Versions match CI (.github/workflows/ci.yml).
MAVEN_IMAGE    := maven:3.9-eclipse-temurin-21
GO_IMAGE       := golang:1.26
NODE_IMAGE     := node:22-alpine
TRIVY_IMAGE    := aquasec/trivy:0.76.2
GITLEAKS_IMAGE := ghcr.io/gitleaks/gitleaks:v8.30.1

CA_MOUNT   := -v $(or $(EXTRA_CA_CERT),/dev/null):/extra-ca.crt:ro
TOOLCHAIN  := docker run --rm -u $(shell id -u):$(shell id -g) -e HOME=/tmp $(CA_MOUNT) \
              -v $(CURDIR)/scripts:/scripts:ro
TRIVY      := docker run --rm $(CA_MOUNT) -v $(CURDIR)/scripts:/scripts:ro \
              -v ticketpulse-trivy-cache:/root/.cache/trivy --entrypoint sh

.PHONY: infra-up infra-down infra-ps infra-logs infra-reset app-up app-down app-logs \
        test test-order-service test-ticket-worker test-web-ui \
        images security-scan scan-config scan-images secret-scan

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

# --- CI, locally -------------------------------------------------------------------------

test: test-order-service test-ticket-worker test-web-ui ## Unit tests / type-checks for all services

test-order-service:
	@mkdir -p $(HOME)/.m2/repository
	$(TOOLCHAIN) -v $(CURDIR)/services/order-service:/src -w /src -v $(HOME)/.m2/repository:/m2 $(MAVEN_IMAGE) \
	  sh -c '. /scripts/ci-env.sh && mvn -B -ntp -Dmaven.repo.local=/m2 test'

test-ticket-worker:
	@mkdir -p $(HOME)/go/pkg/mod $(HOME)/.cache/go-build
	$(TOOLCHAIN) -v $(CURDIR)/services/ticket-worker:/src -w /src \
	  -v $(HOME)/go/pkg/mod:/gomod -v $(HOME)/.cache/go-build:/gocache \
	  -e GOMODCACHE=/gomod -e GOCACHE=/gocache -e GOTOOLCHAIN=local $(GO_IMAGE) \
	  sh -c '. /scripts/ci-env.sh && go vet ./... && go test -race ./...'

test-web-ui:
	@mkdir -p $(HOME)/.npm
	$(TOOLCHAIN) -v $(CURDIR)/services/web-ui:/src -w /src -v $(HOME)/.npm:/tmp/.npm $(NODE_IMAGE) \
	  sh -c '. /scripts/ci-env.sh && npm ci --no-audit --no-fund && npx tsc --noEmit && npm run build'

images: ## Build the three service images (ticketpulse/<service>:local)
	$(COMPOSE) --profile app build --pull

security-scan: scan-config scan-images ## Trivy: config misconfigurations + CRITICAL CVEs in local images

scan-config:
	$(TRIVY) -v $(CURDIR):/src:ro $(TRIVY_IMAGE) -c '. /scripts/ci-env.sh && \
	  trivy config --exit-code 1 --severity HIGH,CRITICAL --ignorefile /src/.trivyignore \
	    --skip-dirs "**/node_modules" /src'

scan-images: images
	$(TRIVY) -v /var/run/docker.sock:/var/run/docker.sock:ro -v $(CURDIR):/src:ro $(TRIVY_IMAGE) -c '. /scripts/ci-env.sh && \
	  rc=0; for svc in $(SERVICES); do \
	    echo "=== ticketpulse/$$svc:local"; \
	    trivy image --exit-code 1 --severity CRITICAL --ignore-unfixed --ignorefile /src/.trivyignore \
	      --scanners vuln ticketpulse/$$svc:local || rc=1; \
	  done; exit $$rc'

secret-scan: ## Gitleaks over the full git history
	docker run --rm -u $(shell id -u):$(shell id -g) -v $(CURDIR):/repo:ro $(GITLEAKS_IMAGE) \
	  git /repo --redact --no-banner
