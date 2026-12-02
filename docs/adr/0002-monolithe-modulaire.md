# ADR 0002 — core-service en monolithe modulaire

**Statut :** accepté

## Décision
`core-service` est découpé par module métier (`user`, `donation`, `reservation`, `matching`, `gamification`, `moderation`, `shared`), chacun en couches `controller / service / repository / entity / dto / mapper`.

## Règles (vérifiées par `ArchitectureTest`, ArchUnit)
- un controller n'appelle que son service et ne manipule que des DTO ;
- un module n'accède jamais au repository d'un autre module : il passe par son service.

## Conséquences
Un module pourra être extrait en service séparé plus tard sans réécriture.
