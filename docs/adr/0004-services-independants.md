# ADR 0004 — Services indépendants dans un monorepo

**Statut :** accepté — remplace la partie « n3awen-events / POM parent » de l'ADR 0001

## Contexte
Nous voulons que chaque service se construise, se teste et se déploie seul, comme s'il était dans son propre dépôt, tout en gardant un seul dépôt Git pour deux personnes.

## Décision
- **Un dépôt, des projets autonomes.** `core-service`, `notification-service`, `api-gateway` (optionnel) et `frontend` ont chacun leur propre build (`pom.xml` dont le parent est directement Spring Boot, ou `package.json`). Il n'y a plus de POM parent commun ni de module partagé.
- **Événements copiés dans chaque service.** Le contrat de référence est le JSON décrit dans `docs/events/` (README + AsyncAPI). Le consommateur lit en mode tolérant (`@JsonIgnoreProperties(ignoreUnknown = true)`).
- **Une CI/CD par service**, déclenchée uniquement si son dossier change (`paths` dans GitHub Actions). Seul le service modifié est reconstruit et redéployé (`docker compose up -d --no-deps <service>`), avec un tag d'image par service.

## Conséquences
- (+) Indépendance réelle : un changement de notification-service ne reconstruit ni ne redéploie core-service.
- (+) Un service peut être déplacé dans son propre dépôt sans modification.
- (−) Plus de vérification du contrat à la compilation : elle est remplacée par les règles d'évolution de `docs/events/`, la relecture des pull requests et des tests de contrat basés sur les exemples JSON.
- (−) Les versions des bibliothèques (Spring Boot, etc.) peuvent diverger entre services : on les met à jour ensemble par choix, pas par obligation (Dependabot par service).

## Alternative pour une organisation plus grande
Un Schema Registry (Avro ou Protobuf) qui refuse à l'envoi un message non conforme au schéma.
