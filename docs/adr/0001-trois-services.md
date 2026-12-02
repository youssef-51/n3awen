# ADR 0001 — Deux services métier plutôt que des microservices fins

**Statut :** accepté

## Contexte
Équipe de 2 personnes, PFA de quelques mois. Le sujet demande du temps réel et une architecture événementielle (Kafka).

## Décision
- `core-service` : tout le métier transactionnel (comptes, dons, réservations, matching, points, modération).
- `notification-service` : consomme les événements Kafka, enregistre les notifications, les pousse en WebSocket.
- ~~`n3awen-events` : bibliothèque partagée du contrat des événements.~~ Remplacé par l'ADR 0004 : chaque service a sa copie, le contrat est dans `docs/events/`.

## Conséquences
- La réservation (point critique de concurrence) reste dans une seule transaction et une seule base.
- Kafka garde un vrai rôle : découpler l'envoi des notifications du métier.
- Moins de déploiement et de configuration à maintenir à deux.
