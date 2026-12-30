# ADR 0003 — Routage par Caddy, api-gateway optionnelle

**Statut :** remplacé par [l'ADR 0006](0006-api-gateway-point-d-entree.md) (N3W-53) : le CDC et les diagrammes prévoient la gateway.

## Contexte
Le frontend appelle deux services. `notification-service` reçoit peu de requêtes HTTP (connexion WebSocket et historique des notifications). La sécurité JWT est déjà assurée dans chaque service.

## Décision
Caddy (déjà nécessaire pour le HTTPS) route par chemin :
- `/ws*` et `/api/notifications*` → notification-service ;
- `/api/*` → core-service ;
- le reste → fichiers du frontend.

Le module `api-gateway` (Spring Cloud Gateway) est fourni mais désactivé dans le `pom.xml` racine.

## Conséquences
- Un conteneur Java de moins sur le VPS.
- Si l'encadrant demande une gateway : décommenter le module, ajouter le service au compose et pointer Caddy vers `api-gateway:8080`.
