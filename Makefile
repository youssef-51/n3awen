COMPOSE = docker compose --env-file .env -f infra/docker-compose.yml

.PHONY: help up up-all monitoring down logs test test-back test-core test-notification test-front run-core run-notification demo demo-offline demo-reset keys clean

help: ## affiche cette aide
	@grep -E '^[a-zA-Z_-]+:.*?## ' $(MAKEFILE_LIST) | awk 'BEGIN {FS = ":.*?## "}; {printf "  %-12s %s\n", $$1, $$2}'

up: ## lance l'infrastructure locale (PostgreSQL, Kafka, Redis, MinIO, kafka-ui)
	$(COMPOSE) up -d

up-all: ## lance aussi core-service et notification-service dans Docker
	$(COMPOSE) --profile apps up -d --build

monitoring: ## lance les services dans Docker + Prometheus et Grafana (http://localhost:3000)
	$(COMPOSE) --profile apps --profile monitoring up -d --build

# Premier lancement : crée .env et les clés JWT s'ils manquent
.env:
	cp .env.example .env

keys/private.pem:
	openssl genrsa -out keys/private.pem 2048

keys/public.pem: keys/private.pem
	openssl rsa -in keys/private.pem -pubout -out keys/public.pem

demo: .env keys/public.pem ## lance tout avec le profil demo (données de démo, réservation de 1 min) : http://localhost:8080
	SPRING_PROFILES_ACTIVE=demo $(COMPOSE) --profile apps up -d --build

demo-offline: .env keys/public.pem ## relance la démo sans rien construire ni télécharger (plan B, sans Internet)
	SPRING_PROFILES_ACTIVE=demo $(COMPOSE) --profile apps up -d

demo-reset: ## repart de zéro : efface la base et recharge les données de démo
	$(COMPOSE) --profile apps down -v
	$(MAKE) demo

down: ## arrête les conteneurs
	$(COMPOSE) --profile apps down

logs: ## suit les logs
	$(COMPOSE) --profile apps logs -f

test: test-back test-front ## lance tous les tests

SERVICES = core-service notification-service

test-back: ## tests de chaque service backend, l'un après l'autre
	@for s in $(SERVICES); do echo "==> $$s"; (cd $$s && mvn -B verify) || exit 1; done

test-core: ## tests de core-service seul
	cd core-service && mvn -B verify

test-notification: ## tests de notification-service seul
	cd notification-service && mvn -B verify

run-core: ## lance core-service en local (profil local)
	cd core-service && mvn spring-boot:run -Dspring-boot.run.profiles=local

run-notification: ## lance notification-service en local (profil local)
	cd notification-service && mvn spring-boot:run -Dspring-boot.run.profiles=local

test-front: ## tests frontend
	cd frontend && npm test

keys: ## génère la paire de clés JWT dans keys/
	openssl genrsa -out keys/private.pem 2048
	openssl rsa -in keys/private.pem -pubout -out keys/public.pem

clean: ## supprime les conteneurs ET les volumes (données perdues)
	$(COMPOSE) --profile apps down -v
