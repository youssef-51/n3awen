# core-service

Cœur métier de N3awen : comptes, vérification des associations, dons, réservations, collecte, matching, points, modération. Port **8081**.

Projet Maven **autonome** (parent : Spring Boot 4.1.x, Java 25).

```bash
mvn verify                                              # tests (Docker requis pour Testcontainers)
mvn spring-boot:run -Dspring-boot.run.profiles=local    # infrastructure lancée avec `make up` à la racine
docker build -t n3awen-core .
```

- Schéma `core` (Flyway : `src/main/resources/db/migration`) ; données de démo avec le profil `demo`.
- **Publie** les événements Kafka (outbox) : classes dans `ma.n3awen.core.shared.event`, contrat dans `../docs/events/`.
- Signe les JWT (clé privée `../keys/private.pem`) et publie la clé publique sur `/.well-known/jwks.json`.
- Swagger : http://localhost:8081/swagger-ui.html
