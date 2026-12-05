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
- **US-21 (N3W-30)** : consomme `donation.created`, enregistre une notification par destinataire (idempotent) et la pousse sur `/user/queue/notifications` ; diffuse le pin du don sur `/topic/donations` (associations seulement). `GET /api/notifications` sert au rattrapage hors ligne. Détails et messages : `../docs/events/README.md`, section « Temps réel ».
- Erreurs Kafka : réessais espacés pendant 2 minutes puis abandon journalisé (`KafkaErrorConfig`).
