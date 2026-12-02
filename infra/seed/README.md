# Données de démo

Les données de démo (Marrakech) sont chargées automatiquement par Flyway avec le profil `demo` :

```
core-service/src/main/resources/db/demo/V1000__demo_data.sql
```

Lancer : `make demo`. Mot de passe de tous les comptes : `Demo1234!`

| Compte | Rôle |
|---|---|
| admin@n3awen.ma | Administrateur |
| boulangerie@demo.ma, restaurant@demo.ma, hotel@demo.ma | Donateurs |
| amal@demo.ma, tadamoun@demo.ma, alkhayr@demo.ma | Associations vérifiées |
| nour@demo.ma | Association en attente de vérification |

Les dons expirent 12 h après le chargement : avant chaque répétition, recréer la base avec `make clean && make demo`.
