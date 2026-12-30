# Données de démo

Les données de démo (Marrakech) sont chargées automatiquement par Flyway avec le profil `demo` :

```
core-service/src/main/resources/db/demo/V1000__demo_data.sql      comptes, associations, 3 dons disponibles
core-service/src/main/resources/db/demo/V1001__demo_history.sql   catégories des donateurs + 9 dons déjà collectés (7 derniers jours)
```

Lancer : `make demo`, puis ouvrir http://localhost:8080. Mot de passe de tous les comptes : `Demo1234!`

| Compte | Rôle |
|---|---|
| admin@n3awen.ma | Administrateur |
| boulangerie@demo.ma (boulangerie), restaurant@demo.ma (restaurant), hotel@demo.ma (hôtel) | Donateurs |
| amal@demo.ma (Daoudiate), tadamoun@demo.ma, alkhayr@demo.ma | Associations vérifiées |
| nour@demo.ma | Association en attente de vérification |

L'historique (V1001) remplit le tableau de bord, le classement et les badges : la boulangerie a déjà plus de 100 kg sauvés (badge « Héros Anti-Gaspillage »).

## Démo de 5 minutes, 2 téléphones (CDC, section 12)

1. Téléphone 1, `boulangerie@demo.ma` : « Poster un don » (20 pains, type Pain), moins de 30 secondes.
2. Téléphone 2, `amal@demo.ma` : la notification arrive sans rafraîchir ; réserver, le compte à rebours part (1 minute en profil demo).
3. Téléphone 1 : le même compte à rebours s'affiche ; confirmer la collecte par code ou par QR.
4. Tableau de bord : les kilos, les points et le CO2 évité augmentent.
5. Libération : réserver un autre don avec Amal et ne rien faire, il redevient disponible au bout d'une minute.

## Plan B : sans Internet

1. **Une fois, avec Internet** : `make demo` (télécharge et construit les images).
2. **Le jour J, sans Internet** : brancher le portable, activer un point d'accès local (ou un routeur) sur lequel les téléphones se connectent, puis `make demo-offline`. Rien n'est téléchargé ni reconstruit.
3. Sur les téléphones : `http://<IP du portable>:8080`.

Limites : le fond de carte (OpenStreetMap) a besoin d'Internet, sans lui la carte n’affiche pas son fond ; en HTTP simple, un téléphone ne propose ni l'installation de l'appli ni la géolocalisation (réservées au HTTPS).

Les dons de démo (V1000) expirent 12 h après le chargement : avant chaque répétition, `make demo-reset` recrée la base.
