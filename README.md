# N3awen — Plateforme de don de nourriture en temps réel

N3awen connecte en temps réel les commerces qui ont des surplus alimentaires (boulangeries, restaurants, supermarchés, hôtels) aux associations vérifiées les plus proches, à Marrakech. Réservation limitée dans le temps, preuve de collecte par QR code, impact mesuré (kg sauvés, repas, CO2 évité).

> Projet de Fin d'Année (PFA) — équipe de 2 personnes — soutenance janvier 2027.

## Stack

| Couche | Technologies |
| --- | --- |
| Frontend | React, Vite, TypeScript, Tailwind, PWA, Leaflet, STOMP |
| Backend | Java 25 (LTS), Spring Boot 4.1, Spring Security 7 (JWT RS256), Spring Kafka, Spring WebSocket, Jackson 3 |
| Données | PostgreSQL 16 + PostGIS, Redis 7, MinIO |
| Messagerie | Apache Kafka (mode KRaft) |
| DevOps | Docker Compose, GitHub Actions, Caddy (HTTPS), GHCR |

## Architecture

```
Frontend (PWA) ──HTTPS──▶ Caddy ──▶ core-service (8081)          ──▶ PostgreSQL (core) / Redis / MinIO
                               └──▶ notification-service (8082)  ──▶ PostgreSQL (notification)
core-service ──(outbox)──▶ Kafka ──▶ notification-service ──WebSocket──▶ Frontend
```

- **core-service** : comptes, vérification des associations, dons, réservations, collecte, matching, points, modération, statistiques.
- **notification-service** : consommation Kafka, notifications enregistrées, envoi WebSocket.
- **Chaque service est autonome** : son propre `pom.xml` (ou `package.json`), ses propres classes d'événements, son Dockerfile et sa CI/CD. Le contrat des événements est documenté dans `docs/events/` (voir `docs/adr/0004-services-independants.md`).
- **api-gateway** : optionnelle (voir `docs/adr/0003-routage-caddy-ou-gateway.md`).

## Structure du dépôt

```
core-service/          Spring Boot — cœur métier (monolithe modulaire), projet Maven autonome
notification-service/  Spring Boot — Kafka + WebSocket, projet Maven autonome
api-gateway/           optionnelle (Spring Cloud Gateway)
frontend/              React + Vite (PWA)
infra/                 docker-compose, Caddy, scripts SQL, données de démo
docs/                  CDC, UML, ADR, OpenAPI, contrat des événements (docs/events)
keys/                  clés JWT locales (ignorées par Git)
```

## Démarrage rapide

Prérequis : Docker, Java 25 (JDK Temurin conseillé), Maven 3.9+, Node 20+, OpenSSL.

```bash
cp .env.example .env              # puis adapter les mots de passe
make keys                         # génère les clés JWT dans keys/
make up                           # PostgreSQL, Kafka, Redis, MinIO, kafka-ui

# backend : chaque service se lance seul, depuis son dossier (ou depuis l'IDE)
make run-core              # = cd core-service && mvn spring-boot:run -Dspring-boot.run.profiles=local
make run-notification      # a besoin de core-service (clé publique JWT)

# frontend
cd frontend && npm install && npm run dev
```

| Service | URL locale |
| --- | --- |
| Frontend | http://localhost:5173 |
| api-gateway | http://localhost:8080 en local (`make run-gateway`), 8083 avec `make up-all` |
| core-service | http://localhost:8081 (Swagger : `/swagger-ui.html`) |
| notification-service | http://localhost:8082 |
| kafka-ui | http://localhost:8090 |
| Console MinIO | http://localhost:9001 |
| Mailpit (boîte mail de développement : e-mail de confirmation d'inscription) | http://localhost:8025 |
| Grafana (`make monitoring`) | http://localhost:3000 |
| Prometheus (`make monitoring`) | http://localhost:9090 |

Tout lancer dans Docker (y compris les services Java) : `make up-all`.
Supervision (latence, erreurs, retard Kafka, WebSocket) : `make monitoring`, voir [`docs/observabilite.md`](docs/observabilite.md).
Déploiement sur un VPS (HTTPS, mise à jour à chaque merge, retour arrière) : [`docs/deploiement.md`](docs/deploiement.md).
Mode démo (réservation de 1 minute, données de démonstration) : `make demo`, puis ouvrir http://localhost:8080.
La commande crée `.env` et les clés JWT si elles manquent, construit les images et lance toute la pile (PostgreSQL, Kafka, Redis, MinIO, les deux services et l'interface web). Comptes et scénario : [`infra/seed/README.md`](infra/seed/README.md).

## Conventions

- Une branche par user story : `feature/US-15-reservation`, fusionnée par pull request relue par l'autre membre.
- `main` protégée : pull request + CI verte obligatoires.
- Commits au format [Conventional Commits](https://www.conventionalcommits.org/fr/) : `feat:`, `fix:`, `test:`, `docs:`, `chore:`.
- Une pull request ne touche idéalement qu'**un seul service** : seule sa CI tourne et seul ce service est redéployé.
- Modifier un événement Kafka = modifier `docs/events/` **et** les classes des deux services dans la même pull request (règles dans `docs/events/README.md`).
- Dans core-service : un controller n'appelle que son service ; aucun module n'accède au repository d'un autre (vérifié par ArchUnit).

## Documentation

- Cahier des charges : `docs/cdc/`
- Diagrammes UML (sources PlantUML + images) : `docs/uml/`
- Décisions d'architecture : `docs/adr/`
- Contrat d'API : `docs/api/openapi.yaml`
- Contrat des événements Kafka : `docs/events/` (README + AsyncAPI)

## Versions

| Élément | Version | Pourquoi |
| --- | --- | --- |
| Java | 25 (LTS) | LTS actuelle, supportée par Temurin au moins jusqu'en 2033 |
| Spring Boot | 4.1.x | support open source jusqu'en juillet 2027 ; la 4.2 est trop récente pour un PFA |
| Spring Cloud (api-gateway seulement) | 2025.1.x | release train compatible avec Spring Boot 4.1 |

Pour monter de version (ex. 4.1.3), changer `<version>` du `<parent>` dans le `pom.xml` **de chaque service**, l'un après l'autre si besoin : les services sont indépendants.

Points propres à Spring Boot 4 à connaître :
- starters renommés : `spring-boot-starter-webmvc`, `spring-boot-starter-security-oauth2-resource-server`, `spring-boot-starter-flyway`, `spring-boot-starter-kafka` ;
- un starter de test par technologie (`spring-boot-starter-webmvc-test`, `-data-jpa-test`, `-kafka-test`…) ;
- **Jackson 3** : `import tools.jackson.databind...` (les annotations `com.fasterxml.jackson.annotation` ne changent pas) ; pour personnaliser le mapper, déclarer un bean `JsonMapper` ;
- Testcontainers 2 : `org.testcontainers.postgresql.PostgreSQLContainer`, `org.testcontainers.kafka.KafkaContainer`.

## CI/CD par service

| Workflow | Se déclenche si… | Fait |
| --- | --- | --- |
| `core-service.yml` | `core-service/**` change | tests, puis (sur main) image `n3awen-core` + redéploiement de core-service seul |
| `notification-service.yml` | `notification-service/**` change | idem pour notification-service |
| `frontend.yml` | `frontend/**` change | lint, tests, build, puis image `n3awen-frontend` (Caddy) |
| `infra.yml` | `infra/**` change | valide les fichiers compose et les applique sur le VPS |

Les étapes communes d'image et de déploiement sont dans `_deploy-service.yml` (workflow réutilisable).
Secrets à créer : `VPS_HOST`, `VPS_USER`, `VPS_SSH_KEY`.

> Protection de `main` : comme les workflows ne tournent que si leur dossier change, ne marquez pas leurs jobs comme « required checks » (sinon une PR qui ne touche pas un service resterait bloquée en attente de sa CI).

Revenir à une version précédente d'un service sur le VPS : mettre son SHA dans `.env` (ex. `CORE_TAG=3f2a1bc`) puis `docker compose --env-file .env -f infra/docker-compose.prod.yml up -d core-service`.

## Maven Wrapper (optionnel)

Le wrapper n'est pas inclus. Pour l'ajouter, une fois **dans chaque service** : `cd core-service && mvn wrapper:wrapper`, puis commitez `mvnw`, `mvnw.cmd` et `.mvn/` de ce dossier. On peut ensuite remplacer `mvn` par `./mvnw` dans le Makefile et les workflows.

Ici juste une ligne pour le test des piplines CD
