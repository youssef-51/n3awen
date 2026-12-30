# Contrat des événements Kafka

Les services sont indépendants : **chacun a sa propre copie** des classes d'événements.
- core-service (producteur) : `ma.n3awen.core.shared.event`
- notification-service (consommateur) : `ma.n3awen.notification.event`

Ce dossier est la **référence**. Le vrai contrat est le JSON qui passe dans Kafka, pas les classes Java.
Le détail formel est dans [`asyncapi.yaml`](asyncapi.yaml) (AsyncAPI = l'équivalent d'OpenAPI pour Kafka).

## Tests de contrat (N3W-43)

Le dossier [`examples/`](examples/) contient **un exemple JSON par topic** (`<topic>.v1.json`, 15 fichiers). C'est la référence
que les deux services lisent dans leurs tests, sans en garder de copie :

- core-service (`EventContractTest`) : le JSON réellement produit a les mêmes champs et les mêmes types que l'exemple ;
- notification-service (`EventContractTest`) : l'exemple se lit avec ses classes, et ces classes connaissent chaque champ ;
- chaque topic a un exemple, une classe dans chaque service, et (`KafkaTopicsConfigTest`) un topic Kafka de 3 partitions ;
- aucun champ ne ressemble à un téléphone ou un email ;
- la clé Kafka est l'identifiant du don (`OutboxRelayTest`).

Ces tests tournent sur toute pull request qui touche `docs/events/`. Ajouter un champ fait échouer les tests tant que
l'exemple et les deux copies des classes ne sont pas mis à jour (c'est voulu : règle 3 ci-dessous).

## Règles d'évolution

1. **Ajouter** un champ : autorisé, sans changer la version. Le consommateur l'ignore tant qu'il ne l'utilise pas (`@JsonIgnoreProperties(ignoreUnknown = true)`).
2. **Renommer ou supprimer** un champ, ou changer son type : interdit dans la version actuelle. Créer une version 2 (`version: 2` dans l'enveloppe) ; le producteur publie les deux versions le temps que le consommateur soit mis à jour.
3. Toute modification passe par une **pull request qui modifie ce dossier ET les deux copies** des classes. Le relecteur vérifie que les trois concordent.
4. Aucune donnée personnelle sensible dans les événements (ni email, ni téléphone).

## Enveloppe (commune à tous les événements)

```json
{
  "eventId": "7b0f7c1e-3b7a-4a4c-9d8e-2f3c1a9b6e11",
  "type": "donation.reserved",
  "version": 1,
  "occurredAt": "2026-12-14T10:15:30Z",
  "traceId": "4bf92f3577b34da6a3ce929d0e0e4736",
  "data": { }
}
```

- Clé Kafka : l'identifiant du don (ou de l'association pour `association.*`), pour garder l'ordre des événements d'un même don.
- `eventId` : sert à l'idempotence (table `processed_events` de notification-service).
- Dates en UTC, format ISO 8601.

## Topics

| Topic | Publié quand | Champs de `data` | Notifié à |
|---|---|---|---|
| `donation.created` | un don est publié | donationId, donorId, title, type, weightKg, expireAt, lat, lng, recipientIds, recipients (associationId + distanceM) | associations proches (`recipientIds`) |
| `donation.widened` | personne n'a réservé au bout de 10 min : le rayon passe à 10 km, une seule fois par don | donationId, radiusKm, recipientIds, recipients (associationId + distanceM), title, type, weightKg, expireAt, lat, lng | associations situées entre l'ancien et le nouveau rayon (celles déjà prévenues à la publication ne le sont pas de nouveau) ; pas de diffusion publique |
| `donation.reserved` | une association réserve | donationId, reservationId, donorId, associationId, expiresAt | donateur |
| `donation.released` | la réservation expire sans collecte | donationId, reservationId, donorId, associationId, noShowCount | donateur, association |
| `donation.collected` | le code de collecte est validé | donationId, reservationId, donorId, associationId, weightKg, pointsDonor, pointsAssociation | donateur, association |
| `donation.expired` | l'heure limite est dépassée sans collecte | donationId, donorId | donateur |
| `donation.cancelled` | le donateur annule son don, ou l'association ou le donateur annule une réservation | donationId, donorId, associationId, cancelledBy, reservationId (seulement quand la réservation est annulée) | l'autre partie |
| `association.verified` | l'admin traite une demande | associationId, decision (APPROVED, REJECTED, MORE_INFO), reason | association |
| `association.blocked` | 3 non-collectes depuis la dernière pénalité (30 jours) : −20 points et blocage de 24 h | associationId, blockedUntil, penaltyPoints | association |
| `reservation.disputed` | l'association conteste une non-collecte sous 24 h (« j'étais sur place », N3W-51) | reservationId, donationId, donationTitle, donorId, associationId, associationName | donateur (à confirmer ou refuser) |
| `reservation.dispute_resolved` | le donateur ou un administrateur tranche la réclamation | reservationId, donationId, donationTitle, donorId, associationId, outcome (`ACCEPTED`, `REJECTED`), decidedBy (`DONOR`, `ADMIN`), penaltyCancelled | association (toujours), donateur (si décision admin) |
| `donation.moderated` | un don est masqué (automatiquement après 3 signalements d'associations, ou par un admin), rétabli ou supprimé (N3W-38) | donationId, donationTitle, donorId, action (`HIDDEN`, `RESTORED`, `DELETED`), decidedBy (`SYSTEM`, `ADMIN`), adminIds (administrateurs actifs, seulement pour un masquage `SYSTEM`) | donateur (toujours), administrateurs (masquage automatique) |
| `report.decided` | l'admin accepte ou rejette un signalement, seul ou en masquant, supprimant ou rétablissant le don | reportId, donationId, donationTitle, reporterId, decision (`ACCEPTED`, `REJECTED`) | celui qui avait signalé (un événement par signalement) |
| `badge.earned` | une collecte fait atteindre le seuil de kilos d'un badge (N3W-67, US-26) | userId, badgeCode (`HERO`, `LEGEND`, `AMBASSADOR`), badgeName, thresholdKg | le donateur ou l'association qui vient de gagner le badge (un événement par badge ; type de notification `badge.hero`, `badge.legend` ou `badge.ambassador`) |
| `admin.alert` | 3e blocage en 90 jours : pas de nouveau blocage automatique | kind (`REPEATED_BLOCKS`), associationId, associationName, blocks, windowDays, recipientIds (administrateurs actifs) | administrateurs |

## Exemple complet : `donation.created` (émis par `POST /api/donations`)

```json
{
  "eventId": "0c9d5e0a-6d4b-4b0e-8b9a-5a7f3f1c2d44",
  "type": "donation.created",
  "version": 1,
  "occurredAt": "2026-12-14T10:00:00Z",
  "traceId": "4bf92f3577b34da6a3ce929d0e0e4736",
  "data": {
    "donationId": "00000000-0000-0000-0000-000000001001",
    "donorId": "00000000-0000-0000-0000-000000000102",
    "title": "Couscous du restaurant",
    "type": "PLAT",
    "weightKg": 10.0,
    "expireAt": "2026-12-14T13:00:00Z",
    "lat": 31.6295,
    "lng": -7.9811,
    "recipientIds": ["00000000-0000-0000-0000-000000000201"],
    "recipients": [
      { "associationId": "00000000-0000-0000-0000-000000000201", "distanceM": 800 }
    ]
  }
}
```

Notes : `recipients` (ajouté avec N3W-30, la version reste 1) donne la distance en mètres de chaque association au don, dans le même ordre que `recipientIds` : notification-service en fait « Nouveau don à 800 m ». Un consommateur doit tolérer son absence (événement d'un ancien core-service) : la notification dit alors « près de chez vous ». L'événement est écrit dans la table `outbox_events` dans la même transaction que le don, puis publié sur Kafka par le relais (N3W-52). `recipientIds` vient du module matching (N3W-29) : les associations ACTIVE à moins de 5 km (`n3awen.matching.default-radius-km`), de la plus proche à la plus éloignée. Redis Geo (`GEOSEARCH`, clé `geo:associations`) répond en premier ; si Redis est indisponible, la même recherche est faite dans PostgreSQL (`ST_DWithin`). L'index contient les associations dont le compte est ACTIVE : ajout à l'approbation du dossier, retrait à la suspension ou au bannissement (`MatchingService.refreshAssociation`), et reconstruction depuis PostgreSQL au démarrage puis toutes les 5 minutes (`n3awen.matching.reindex-delay`).

## Exemple complet : `donation.reserved`

```json
{
  "eventId": "7b0f7c1e-3b7a-4a4c-9d8e-2f3c1a9b6e11",
  "type": "donation.reserved",
  "version": 1,
  "occurredAt": "2026-12-14T10:15:30Z",
  "traceId": "4bf92f3577b34da6a3ce929d0e0e4736",
  "data": {
    "donationId": "00000000-0000-0000-0000-000000001001",
    "reservationId": "5d1c2b3a-0000-4000-8000-000000000001",
    "donorId": "00000000-0000-0000-0000-000000000102",
    "associationId": "00000000-0000-0000-0000-000000000201",
    "expiresAt": "2026-12-14T10:30:30Z"
  }
}
```

## Exemple complet : `donation.expired` (émis par `DonationExpirationJob`)

```json
{
  "eventId": "a3e1c5d2-8f4b-4c6e-9b1a-7d2f0c3e4a55",
  "type": "donation.expired",
  "version": 1,
  "occurredAt": "2026-12-14T13:00:20Z",
  "traceId": null,
  "data": {
    "donationId": "00000000-0000-0000-0000-000000001001",
    "donorId": "00000000-0000-0000-0000-000000000102"
  }
}
```

Notes : le job passe toutes les 30 s (réglable avec `n3awen.donations.expiration-delay`). Il ne touche que les dons `AVAILABLE` dont `expire_at` est dépassé. Un don `RESERVED` garde sa réservation jusqu'à son `expiresAt` ; si elle est libérée après l'heure limite, le don redevient `AVAILABLE` et expire au passage suivant. Le changement de statut et l'événement sont écrits dans la même transaction (outbox).

## Exemple complet : `donation.released` (émis par `ReservationReleaseJob`)

```json
{
  "eventId": "5d0b7c1e-2a9f-4e3d-8c64-1f7a9b2d3e66",
  "type": "donation.released",
  "version": 1,
  "occurredAt": "2026-12-14T13:15:10Z",
  "traceId": null,
  "data": {
    "donationId": "00000000-0000-0000-0000-000000001001",
    "reservationId": "00000000-0000-0000-0000-000000002001",
    "donorId": "00000000-0000-0000-0000-000000000102",
    "associationId": "00000000-0000-0000-0000-000000000201",
    "noShowCount": 1
  }
}
```

Notes : le job passe toutes les 15 s (réglable avec `n3awen.reservations.release-delay`). Il libère les réservations `ACTIVE` dont `expiresAt` est dépassé : la réservation passe `RELEASED`, le don repasse `AVAILABLE` et l'événement est écrit dans la même transaction (outbox). `noShowCount` est le nombre de réservations `RELEASED` de l'association sur la fenêtre de pénalité (30 jours), celle qui vient d'être libérée comprise. Une annulation volontaire est `CANCELLED` et ne compte pas. Si l'heure limite du don est aussi passée, `DonationExpirationJob` le fait expirer au passage suivant. Scénario 5 en mode demo (TTL 1 min) : réserver un don, ne rien faire pendant une minute, le don revient sur la carte.

## Vérifier le contrat dans les tests

- core-service : un test sérialise chaque événement et compare le JSON aux exemples de ce dossier.
- notification-service : un test lit les exemples JSON (copiés dans `src/test/resources/events/`) et vérifie qu'ils se désérialisent correctement.

## Exemple complet : `donation.collected` (émis par `POST /api/reservations/{id}/collect`)

```json
{
  "eventId": "9c1e4a7b-6d2f-4b8a-a3e5-0f2d7c8b1a44",
  "type": "donation.collected",
  "version": 1,
  "occurredAt": "2026-12-14T13:08:42Z",
  "traceId": null,
  "data": {
    "donationId": "00000000-0000-0000-0000-000000001001",
    "reservationId": "00000000-0000-0000-0000-000000002001",
    "donorId": "00000000-0000-0000-0000-000000000102",
    "associationId": "00000000-0000-0000-0000-000000000201",
    "weightKg": 12.5,
    "pointsDonor": 0,
    "pointsAssociation": 0
  }
}
```

Notes : le donateur saisit le code à 6 chiffres que l'association lui dicte. Réservation `COLLECTED`, don `COLLECTED` et événement sont écrits dans la même transaction (outbox). Chaque code faux est enregistré (`failed_attempts`) ; le 5e de suite bloque la validation 5 minutes (`collect_locked_until`, erreur 429 `PICKUP_CODE_LOCKED`), même pour le bon code. `pointsDonor` et `pointsAssociation` valent 0 tant que le ticket des points n'est pas livré : il les calculera avant la publication.

## Consommation : une seule fois, erreurs et topics de rejet (DLT)

Kafka livre « au moins une fois » : un événement peut arriver deux fois. notification-service le traite **une seule fois** :

1. Dans une seule transaction, il enregistre l'`eventId` dans `processed_events` (`INSERT ... ON CONFLICT DO NOTHING`) et écrit les notifications. Si `eventId` existe déjà, l'événement est ignoré. Si la transaction échoue, l'`eventId` n'est pas enregistré et l'événement pourra être retraité.
2. `processed_events` est vidée chaque nuit (3 h 30) des événements de plus de 7 jours (`n3awen.processed-events.retention`, même durée que la rétention Kafka).

En cas d'erreur de traitement :

| Cas | Comportement |
|---|---|
| Erreur passagère (base indisponible...) | 3 nouvelles tentatives espacées de 2 s, 6 s puis 18 s (`n3awen.kafka.retry.*`) |
| Les 3 tentatives échouent | le message part dans `<topic>.DLT` (ex. `donation.created.DLT`, 3 partitions) et la lecture continue |
| Message illisible (JSON invalide) | pas de nouvelle tentative, directement dans `<topic>.DLT` |
| Envoi dans le topic de rejet impossible | le message est relu et retraité : il n'est abandonné qu'une fois sauvegardé |
| Version d'événement non gérée | ignoré avec un avertissement dans les journaux |

Le message du topic de rejet est **identique à l'original** (même clé, même contenu). Les en-têtes `kafka_dlt-original-topic`, `kafka_dlt-exception-message` et `kafka_dlt-exception-stacktrace` donnent la raison de l'échec. La métrique `notification.events.dead_lettered` (étiquette `topic`) compte les messages rejetés : toute valeur supérieure à 0 mérite une alerte.

Rejouer après correction de la cause : relire `<topic>.DLT` et republier chaque message dans le topic d'origine avec la même clé. L'idempotence rend ce rejeu sans risque : un événement déjà traité est ignoré.

Lecture tolérante : un champ inconnu dans l'enveloppe ou dans `data` est ignoré (`@JsonIgnoreProperties(ignoreUnknown = true)`), car ajouter un champ ne change pas la version. Les événements ne contiennent ni téléphone ni email ; `EventContractTest` le vérifie sur les exemples JSON.

## Temps réel : WebSocket (STOMP)

notification-service consomme `donation.created` et les événements de cycle de vie (`donation.reserved`, `released`, `collected`, `expired`, `cancelled`), chacun une seule fois par `eventId` (table `processed_events`), enregistre **une notification par destinataire**, connecté ou non, puis, après le commit, la pousse en direct. Le navigateur se connecte sur `/ws` en envoyant `Authorization: Bearer <JWT>` dans la trame STOMP `CONNECT` (battement de cœur de 10 s dans les deux sens).

| Destination | Qui peut s'abonner | Contenu |
|---|---|---|
| `/user/queue/notifications` | tout utilisateur connecté (il ne reçoit que SES messages) | `id, type, title, message, donationId, donationTitle, distanceM, lat, lng, expireAt, weightKg, donationCreatedAt, createdAt, points, noShowCount` (les champs qui ne s'appliquent pas au type valent `null`) |
| `/topic/donations` | associations et administrateurs | `donationId, status, lat, lng, expireAt` : un don vient d'apparaître (`AVAILABLE`, avec position) ou change de statut (`RESERVED`, `AVAILABLE`, `COLLECTED`, `EXPIRED`, `CANCELLED`, sans position). Aucune donnée personnelle ; le frontend recharge sa carte. |

Toute autre destination est refusée. Une association hors ligne ne reçoit rien en direct : elle retrouve ses notifications avec `GET /api/notifications` à la reconnexion.

**Mesure du délai** (objectif : moins de 2 s au p95) : le champ `donationCreatedAt` du message est l'heure de publication du don ; le navigateur la compare à l'heure de réception (affichée dans la console en développement). Côté serveur, la métrique Micrometer `notification.delivery.delay` (`/actuator/prometheus`) donne le délai publication -> envoi WebSocket avec ses percentiles.

### Notifications de cycle de vie (US-22)

| Événement | Destinataires | Statut diffusé sur `/topic/donations` | Texte (français, enregistré) |
|---|---|---|---|
| `donation.reserved` | donateur | `RESERVED` (le don quitte la carte) | « Votre don « X » a été réservé par une association : elle a 15 min pour venir le récupérer. » |
| `donation.released` | donateur et association | `AVAILABLE` (le don revient) | donateur : « ... est de nouveau disponible » ; association : « Votre réservation de « X » a expiré sans collecte. Non-collectes récentes : n. » (`noShowCount`) |
| `donation.collected` | donateur et association | `COLLECTED` | « Collecte confirmée : votre don « X », 10 kg (+15 points). » (points absents tant qu'ils valent 0) |
| `donation.expired` | donateur | `EXPIRED` | « Votre don « X » a expiré sans être collecté. » |
| `donation.cancelled` | l'autre partie. Don annulé (sans `reservationId`) : l'association si une réservation était en cours. Réservation annulée (avec `reservationId`) : le donateur si `cancelledBy = ASSOCIATION`, l'association si `cancelledBy = DONOR` | `CANCELLED` (don annulé) ou `AVAILABLE` (réservation annulée : le don revient) | |

- Les événements ne portent que des identifiants. Le **titre** du don vient de `donation.created`, retenu par notification-service dans la table `donation_info` (purgée après 90 jours, comme les notifications). Pour un don créé avant ce service, le texte n'a pas de titre (« Votre don a expiré... ») et le frontend affiche le texte du serveur.
- Le frontend affiche un texte traduit (français, arabe) construit avec le type, le titre, le poids et les points ; le champ `message` n'est qu'un repli.
- Le donateur ne peut pas s'abonner à `/topic/donations` (réservé aux associations et administrateurs).
- `donation.cancelled` est émis par core-service quand un donateur annule son don disponible (N3W-20 : `cancelledBy = DONOR`, sans association, donc personne n'est notifié et seule la carte des associations est mise à jour). L'annulation d'une **réservation** (N3W-23, `DELETE /api/reservations/{id}`) par l'association (`cancelledBy = ASSOCIATION`) ou par le donateur (`cancelledBy = DONOR`) émet le même événement avec en plus `reservationId` : le don redevient `AVAILABLE`, la réservation passe `CANCELLED` et ne compte jamais comme une non-collecte. Le masquage automatique d'un don signalé par 3 associations (N3W-37, `HIDDEN`) émet aussi `donation.cancelled` (`cancelledBy = DONOR`, sans association ni `reservationId`) : l'événement ne sert qu'à retirer le pin des cartes, personne n'est notifié Il en va de même quand l'admin masque ou supprime un don (N3W-38). Quand l'admin rétablit un don masqué, core-service republie `donation.created` avec `recipientIds` et `recipients` vides : les cartes récupèrent le pin, aucune notification de « nouveau don » n'est envoyée. Le donateur, les administrateurs et ceux qui ont signalé sont prévenus par `donation.moderated` et `report.decided`, jamais avec le motif de l'admin ni l'identité de ceux qui ont signalé. Une réservation dont le délai est écoulé ne s'annule plus (409 `RESERVATION_EXPIRED`) : le job de libération la traite comme une non-collecte. La notification enregistrée a alors le type `reservation.cancelled` (et non `donation.cancelled`), pour que l'écran affiche « réservation annulée » et non « don annulé ».
- Les compte à rebours (N3W-49) relisent encore l'état toutes les 5 s après l'expiration comme filet de sécurité ; le message de libération les rafraîchit immédiatement.
