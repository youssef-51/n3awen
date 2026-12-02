# N3awen — Diagrammes UML

Diagrammes UML du projet N3awen (plateforme de don de nourriture en temps réel, Marrakech), alignés sur le CDC v1.1.

## Contenu

| Dossier | Contenu |
| --- | --- |
| `plantuml/` | Sources PlantUML (`.puml`) + style commun `_style.iuml` |
| `png/` | Images PNG, prêtes pour le rapport |
| `svg/` | Images vectorielles SVG (zoom sans perte) |

## Diagrammes

| N° | Fichier | Type |
| --- | --- | --- |
| 01 | `01_cas_utilisation` | Cas d'utilisation |
| 02 | `02_classes_domaine` | Classes (modèle du domaine) |
| 03 | `03_sequence_creation_don` | Séquence : publication d'un don + notification temps réel |
| 04 | `04_sequence_reservation_collecte` | Séquence : réservation + collecte par QR code |
| 05 | `05_sequence_liberation_ttl` | Séquence : libération automatique (TTL) |
| 06 | `06_sequence_verification_association` | Séquence : inscription et vérification d'une association |
| 07 | `07_etats_don` | États : cycle de vie d'un don |
| 08 | `08_etats_reservation_compte` | États : réservation et compte association |
| 09 | `09_activite_parcours_don` | Activité : parcours complet d'un don |
| 10 | `10_composants` | Composants : architecture des 3 services |
| 11 | `11_deploiement` | Déploiement : VPS de démo + CI/CD |
| 12 | `12_paquets_core_service` | Paquets : structure de core-service |

## Régénérer les images

Prérequis : Java 11+ et Graphviz (`dot`), plus `plantuml.jar`.

```bash
cd plantuml
java -jar plantuml.jar -charset UTF-8 -tpng -o ../png 0*.puml 1*.puml
java -jar plantuml.jar -charset UTF-8 -tsvg -o ../svg 0*.puml 1*.puml
```

Chaque fichier inclut `_style.iuml` : gardez-le dans le même dossier.
Vous pouvez aussi ouvrir les `.puml` dans VS Code (extension PlantUML) ou IntelliJ (plugin PlantUML Integration).
