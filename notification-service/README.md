# notification-service

Consomme les événements Kafka, enregistre les notifications et les pousse en WebSocket (STOMP sur `/ws`). Port **8082**.

Projet Maven **autonome** (parent : Spring Boot 4.1.x, Java 25).

```bash
mvn verify
mvn spring-boot:run -Dspring-boot.run.profiles=local    # core-service doit tourner (clé publique JWT)
docker build -t n3awen-notification .
```

- Schéma `notification` (tables `notifications`, `processed_events`).
- **Lit** les événements avec sa propre copie des classes (`ma.n3awen.notification.event`), en mode tolérant. Contrat : `../docs/events/`.
- Test de contrat : `EventContractTest` lit les exemples de `src/test/resources/events/`.
- Vérifie les JWT avec la clé publique de core-service (`CORE_JWKS_URI`).
