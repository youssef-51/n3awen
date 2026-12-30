# Tests E2E des 5 scénarios de la démo (N3W-58)

Cinq scénarios du CDC (section 17), joués sur de vrais navigateurs contre la vraie pile (frontend, core-service,
notification-service, Kafka, PostgreSQL) en profil `demo`.

| #   | Scénario                            | Ce qui est vérifié                                                                                                                       |
| --- | ----------------------------------- | ---------------------------------------------------------------------------------------------------------------------------------------- |
| 1   | Le donateur publie un don           | formulaire refusé s'il est vide ; publication de bout en bout en moins de 30 s                                                           |
| 2   | Une association proche est notifiée | alerte visible en moins de 2 s, page jamais rechargée, don déjà dans la carte                                                            |
| 3   | L'association réserve               | code à 6 chiffres, compte à rebours chez l'association et chez le donateur (écart ≤ 5 s), don absent de la carte d'une autre association |
| 4   | Collecte par code                   | statut « Récupéré », +5 kg, +50 points (donateur) et +25 points (association), tableaux de bord mis à jour sans rechargement             |
| 5   | L'association ne vient pas          | à la fin de la réservation (1 min en profil demo), le don revient sur la carte et les deux parties sont prévenues                        |

Quatre navigateurs sont ouverts en parallèle : Boulangerie Guéliz (donateur), Association Amal, Association Tadamoun
(observatrice) et Association Al Khayr (celle qui ne vient pas). Comptes : voir `infra/seed/README.md`.
Chaque exécution publie ses propres dons (titre unique) : on peut relancer sans vider la base. À la fin, le test
annule le don du scénario 5 et, si Al Khayr a atteint 3 non-collectes, lève son blocage (compte administrateur).

## Lancer

```
make demo                 # ou, sans make : voir README (profil demo)
cd frontend
npm ci
npx playwright install chromium
npm run e2e               # http://localhost:8088 par défaut
E2E_BASE_URL=https://... npm run e2e    # une URL déployée (profil demo obligatoire : comptes et TTL de 1 minute)
```

Variables : `E2E_BASE_URL`, `E2E_NOTIFY_MS` (défaut 2000), `E2E_RESERVATION_TTL_S` (défaut 60).
Le scénario 5 dure un peu plus d'une minute. Sur un échec : `npx playwright show-report`
(traces, captures et vidéo dans `playwright-report/` et `test-results/`).

## En CI

`.github/workflows/e2e.yml` : trop lourd (10 à 15 minutes) pour tourner à chaque push, il est à la demande. Sur une
pull request, ajoutez l'étiquette `e2e` : il construit la pile en profil demo dans le runner et joue les 5 scénarios
(retirez puis remettez l'étiquette pour relancer). Il se lance aussi à la main (Actions > e2e > Run workflow) et
après un déploiement (`workflow_call`) avec l'URL déployée.
