# Observabilité

Chaque requête est traçable d'un service à l'autre, et l'état du système se lit dans un tableau de bord.

## Lancer la supervision

```bash
make monitoring        # services Java dans Docker + Prometheus + Grafana
```

| Outil | URL | Rôle |
| --- | --- | --- |
| Grafana | http://localhost:3000 | tableau de bord « N3awen : vue d'ensemble » (dossier N3awen), lecture sans identifiant ; administrateur `admin` / `GRAFANA_ADMIN_PASSWORD` (défaut `admin`) |
| Prometheus | http://localhost:9090 | stocke les métriques 7 jours ; page Status > Targets : les deux services doivent être « UP » |
| kafka-ui | http://localhost:8090 | topics, messages, groupes de consommateurs |

Si un port est déjà pris sur votre poste : `GRAFANA_PORT` et `PROMETHEUS_PORT` dans `.env`.
Prometheus lit les services par leur nom dans le réseau Docker : ils doivent tourner dans Docker (profil `apps`), pas depuis l'IDE.

## Ce que montre le tableau de bord

| Panneau | Question à laquelle il répond |
| --- | --- |
| Services en ligne | les deux services répondent-ils ? (2 = oui) |
| Erreurs serveur (5xx) | y a-t-il eu des plantages ces 5 dernières minutes ? |
| Événements en attente (outbox) | Kafka suit-il ? Proche de 0 normalement ; monte si Kafka est arrêté |
| Connexions WebSocket | combien de navigateurs reçoivent les notifications en direct |
| Événements rejetés (DLT) | notification-service a-t-il abandonné des événements après 3 essais |
| Requêtes par seconde, latence p95, erreurs | la santé de chaque service (4xx : erreur du client ; 5xx : erreur du serveur) |
| Recherche de dons proches, p95 | objectif du cahier des charges : moins de 200 ms |
| Retard Kafka par topic | messages publiés mais pas encore lus par notification-service |
| Connexions à la base | utilisation du pool de connexions PostgreSQL |

## Actuator

Sur chaque service (core-service 8081, notification-service 8082) :

| Endpoint | Contenu |
| --- | --- |
| `/actuator/health` | état (et `/health/liveness`, `/health/readiness`) |
| `/actuator/info` | nom, description, version de Java |
| `/actuator/metrics` | liste des métriques ; `/actuator/metrics/n3awen.outbox.pending` pour une seule |
| `/actuator/prometheus` | toutes les métriques au format Prometheus |

Ces endpoints ne demandent pas d'identifiant (Prometheus ne s'authentifie pas) : **ne jamais les exposer sur Internet**.
Caddy ne route que `/api`, `/ws` et la clé publique JWT ; les ports des services ne sont pas publiés en production.

## Suivre une requête avec le traceId

Chaque requête HTTP reçoit un `traceId` (32 caractères hexadécimaux) créé par Micrometer Tracing, ou repris de l'en-tête
`traceparent` s'il existe. C'est l'api-gateway qui le crée (N3W-53), le transmet aux services et le renvoie dans
l'en-tête de réponse `X-Trace-Id` : c'est l'identifiant à chercher dans les logs. Il figure dans chaque ligne de log.

- **Logs lisibles (développement)** : `INFO [core-service,4bf92f3577b34da6a3ce929d0e0e4736,00f067aa0ba902b7] ...`
- **Logs JSON (production, `LOGGING_STRUCTURED_FORMAT_CONSOLE=ecs`)** : champ `trace.id` sur chaque ligne.

Le `traceId` traverse Kafka : core-service l'écrit dans l'enveloppe de l'événement (champ `traceId`, voir
`docs/events/README.md`), et notification-service le remet dans ses logs pendant le traitement de l'événement.
Pour suivre « un don publié » de bout en bout : prendre le `traceId` de la ligne `POST /api/donations` de core-service
puis chercher le même identifiant dans les logs de notification-service.

```bash
docker compose -f infra/docker-compose.yml --profile apps logs core-service notification-service | grep 4bf92f3577b34da6a3ce929d0e0e4736
```

Choix : le contexte de trace n'est pas transporté dans un en-tête Kafka, parce que l'événement est publié par le
relais de l'outbox (un autre thread, 0,5 s plus tard) qui a déjà perdu le contexte de la requête. Le champ de
l'enveloppe, écrit au moment de la requête, est le seul moyen fiable.

Sur le VPS de production, Prometheus et Grafana forment le profil `monitoring` du compose de production, ouverts seulement sur `127.0.0.1` (tunnel SSH) : voir [`deploiement.md`](deploiement.md).
