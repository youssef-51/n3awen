# ADR 0006 : api-gateway, point d'entrée unique

**Statut :** accepté (N3W-53). Remplace [l'ADR 0003](0003-routage-caddy-ou-gateway.md).

## Contexte
Le CDC (sections 8 et 9) et les diagrammes 03 et 10 prévoient une gateway devant les services. L'ADR 0003 l'avait rendue
optionnelle, avec Caddy seul pour le routage.

## Décision
`api-gateway` (Spring Cloud Gateway, port 8080) est le seul service que Caddy appelle pour l'API :

```
navigateur -> Caddy (HTTPS, fichiers du frontend) -> api-gateway -> core-service (8081)
                                                                 -> notification-service (8082)
```

Elle fait quatre choses, sans logique métier :
- **Sécurité** : vérifie le JWT (RS256, clé publique de core-service via JWKS) ; 401 si le jeton manque ou est faux,
  403 si le rôle ne convient pas (`/api/admin/**` : ADMIN). Routes publiques : `/api/auth/**`, `/api/public/**`,
  la clé JWKS, les photos (GET), `/ws/**` (le jeton est vérifié à la trame STOMP CONNECT).
- **Limites par IP** : 60 requêtes par minute sur `/api/**`, 5 connexions par minute ; 429 `RATE_LIMITED` avec
  `Retry-After`. Compteurs dans Redis, fenêtre fixe d'une minute.
- **Identité transmise** : supprime tout en-tête `X-User-*` envoyé par le client, puis ajoute `X-User-Id` et
  `X-User-Role` d'après le JWT vérifié.
- **Traçabilité** : crée le `traceId` (en-tête W3C `traceparent`) s'il n'existe pas, le transmet aux services et le
  renvoie dans `X-Trace-Id`. CORS limité à l'URL du frontend.

## Conséquences
- core-service et notification-service vérifient toujours le JWT eux-mêmes : la gateway ne remplace pas leur sécurité.
- La limite par IP de core-service (N3W-54) reste dans le code mais est désactivée derrière la gateway
  (`RATE_LIMIT_ENABLED=false`) : sans cela, toutes les requêtes auraient l'IP de la gateway et partageraient
  un seul quota. Elle protège core-service si on l'expose un jour sans gateway.
- Un conteneur Java de plus sur le VPS (heap limitée comme les autres, voir N3W-44).
- En développement sans Docker : `make run-gateway` en plus de `make run-core` et `make run-notification` ;
  `npm run dev` passe par la gateway (`VITE_GATEWAY_URL` pour changer l'adresse).
