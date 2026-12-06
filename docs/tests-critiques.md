# Tests critiques (CDC v1.1, section 17)

Les six scénarios qui doivent rester verts en CI, et le test qui prouve chacun.
Les tests « Testcontainers » démarrent de vrais PostgreSQL, Kafka et Redis (Docker requis ; sans Docker ils sont ignorés).

| # | Scénario du CDC | Test | Type |
|---|-----------------|------|------|
| 1 | 10 threads réservent le même don : 1 succès, 9 réponses 409 | `ReservationConcurrencyTest.ten_associations_racing_for_the_same_donation_give_one_success_and_nine_409` | Testcontainers (PostgreSQL) |
| 2 | Même `Idempotency-Key` envoyée deux fois : une seule réservation | `ReservationConcurrencyTest.the_same_idempotency_key_sent_twice_returns_the_same_reservation` ; `ReservationServiceTest.replaying_the_same_key_returns_the_same_reservation_without_reserving_again` | Testcontainers + unitaire |
| 3 | Réservation expirée (`Clock` simulée) : le job la libère et publie `donation.released` | `ReservationReleaseIntegrationTest.scenario_5_a_reservation_not_collected_within_the_demo_ttl_frees_the_donation` ; `ReservationReleaseServiceTest.uses_the_injected_clock_so_time_can_be_advanced_without_waiting` | Testcontainers + unitaire |
| 4 | Code faux 5 fois : blocage ; code juste après expiration : refus | `ReservationCollectIntegrationTest.five_wrong_codes_lock_the_confirmation_for_five_minutes_even_for_the_right_code` ; `…a_code_after_expiry_is_refused_and_the_donation_stays_reserved` | Testcontainers (PostgreSQL) |
| 5 | Même événement Kafka consommé deux fois : une seule notification | `DonationCreatedFlowIntegrationTest.the_same_event_delivered_twice_by_kafka_creates_a_single_notification` ; `DonationNotificationServiceTest.a_redelivered_event_is_ignored_completely` | Testcontainers (PostgreSQL, Kafka) + unitaire |
| 6 | Don à 4,9 km : l'association est notifiée ; à 5,1 km : non | `MatchingIntegrationTest.a_donation_at_4_9_km_notifies_the_association_and_one_at_5_1_km_does_not` | Testcontainers (PostGIS, Redis) |

## Autres exigences

- **Couverture JaCoCo** : `mvn verify` dans `core-service` échoue sous 60 % d'instructions couvertes
  (propriété `jacoco.minimum.coverage` dans le `pom.xml`). Rapport : `core-service/target/site/jacoco/index.html`.
  Sans Docker, les tests d'intégration sont ignorés et la couverture baisse : lancer alors `mvn verify -Djacoco.skip=true`.
- **ArchUnit** (`core-service/src/test/java/ma/n3awen/core/ArchitectureTest.java`) :
  - un controller n'appelle jamais un repository ;
  - aucun module n'utilise le repository d'un autre module (les 7 modules sont couverts) ;
  - `shared` ne dépend d'aucun module métier ;
  - les méthodes publiques des controllers ne renvoient que des DTO, des types du JDK ou de Spring.
- **Cycles entre modules** : `donation ↔ user` et `matching ↔ user` existent encore (appels de service à service).
  Il n'y a donc pas de règle « aucun cycle » pour l'instant.
