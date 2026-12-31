# Déploiement sur un VPS (N3W-44)

Résultat visé : l'application est accessible en HTTPS sur votre domaine, et **chaque merge sur `main` met le service
concerné à jour sur le VPS**, avec retour automatique à la version précédente si la nouvelle ne démarre pas.

```
 merge sur main ──► GitHub Actions ──► construit l'image ──► GHCR  ghcr.io/<compte>/n3awen-core:<SHA du commit>
                                  └──► SSH vers le VPS ──► bash infra/deploy.sh deploy core-service <SHA>
                                                              ├─ docker compose pull + up -d  (ce service seulement)
                                                              ├─ attend l'état « healthy » (HEALTHCHECK /actuator/health)
                                                              └─ si échec : remet la version précédente et fait échouer le job
```

Les images sont publiées à chaque merge, mais le déploiement ne démarre que lorsque la **variable de dépôt
`DEPLOY_ENABLED` vaut `true`** (étape C). Tant qu'elle n'existe pas, la CI reste verte même sans VPS.

## Ce qu'il faut avoir avant de commencer

| Quoi | Détail |
|---|---|
| Un VPS | Ubuntu 24.04, **4 Go de RAM minimum** (8 Go si vous activez Prometheus et Grafana), une adresse IPv4 publique, accès SSH par clé |
| Un domaine | deux enregistrements DNS de type **A** vers l'IP du VPS : `n3awen.exemple.ma` **et** `files.n3awen.exemple.ma` (liens signés des récépissés) |
| Un serveur SMTP | Brevo, Mailjet ou Gmail (mot de passe d'application) : identifiant, mot de passe, adresse d'expédition |
| Le dépôt | public : le VPS le clone et télécharge les images sans identifiant (étape B, paquets publics) |

Le prix et les offres des hébergeurs changent : vérifiez-les sur le site de l'hébergeur avant de commander.

Dans ce guide, « `docker compose` » désigne `docker compose --env-file .env -f infra/docker-compose.prod.yml`, lancé depuis
`~/n3awen`. Pour l'écrire plus court : `alias dc='docker compose --env-file .env -f infra/docker-compose.prod.yml'`.

## Option AWS : créer le serveur EC2

Console AWS > choisir la région en haut à droite (Europe : Francfort `eu-central-1` ou Paris `eu-west-3`) > **EC2**.

1. **Instances > Launch instances.** Nom : `n3awen`.
2. **Image** : *Ubuntu Server 24.04 LTS*. **Type** : `t3.medium` (4 Go) ; `t3.large` (8 Go) si vous activez la supervision.
3. **Key pair** : *Create new key pair*, type ED25519, format `.pem`. Le fichier se télécharge une seule fois : gardez-le.
4. **Network settings > Create security group**, avec trois règles d'entrée : SSH (22) depuis *My IP*, HTTP (80) et HTTPS (443) depuis *Anywhere*.
   N'ouvrez rien d'autre : PostgreSQL, Kafka, Redis et MinIO restent à l'intérieur de Docker.
5. **Storage** : 30 Go, type gp3. Puis **Launch instance**.
6. **Elastic IPs > Allocate Elastic IP address > Allocate**, puis *Actions > Associate Elastic IP address* et choisir l'instance.
   Sans cela, l'adresse change à chaque arrêt de l'instance et le DNS ne pointe plus vers elle.
7. **DNS** : deux enregistrements A (`n3awen.exemple.ma` et `files.n3awen.exemple.ma`) vers l'Elastic IP. Avec Route 53 :
   *Hosted zones > votre zone > Create record*. Chez un autre registrar : même chose dans son interface.
8. **Se connecter** depuis votre poste (PowerShell ou Git Bash) :
   ```bash
   ssh -i chemin/vers/n3awen.pem ubuntu@<Elastic IP>
   ```
   Sous Windows, si SSH refuse la clé (« permissions too open »), n'en laisser l'accès qu'à votre utilisateur :
   `icacls n3awen.pem /inheritance:r /grant:r "%USERNAME%:R"` (cmd) puis relancer.

Sur AWS, l'utilisateur initial est `ubuntu` (et non `root`). Deux façons de suivre l'étape A :
- **Le plus simple** : garder `ubuntu` comme utilisateur de déploiement. Passer les commandes de l'étape A avec `sudo`,
  sauter la création de l'utilisateur `deploy` (point 1) et le pare-feu `ufw` (point 3, le groupe de sécurité le remplace), et utiliser
  `VPS_USER` = `ubuntu`. Le dossier du dépôt est alors `/home/ubuntu/n3awen`, que la CD retrouve par `cd ~/n3awen`.
- Ou créer `deploy` comme décrit, en copiant les clés depuis `/home/ubuntu/.ssh/authorized_keys`.

Dans la suite, remplacez `deploy@` par `ubuntu@` si vous gardez `ubuntu`.

Particularités d'AWS :
- Les instances `t3` fonctionnent par crédits de CPU : pendant le test de charge, regardez *CPUCreditBalance* dans CloudWatch (onglet *Monitoring* de l'instance).
  Le mode « illimité » des `t3` peut être facturé en plus si le CPU reste haut.
- Créez une alerte de budget : *Billing and Cost Management > Budgets > Create budget* (par exemple 10 USD par mois).
- Pour envoyer les emails, AWS SES est limité aux adresses vérifiées tant que le compte est en « sandbox » : préférez Brevo, Mailjet ou Gmail pour la soutenance.
- Après la soutenance : *Instance state > Terminate*, puis *Release Elastic IP* (une adresse non associée est facturée), pour arrêter la facturation.

## A. Préparer le VPS (une fois)

Se connecter en `root` (sur AWS : voir ci-dessus, `ubuntu` avec `sudo`), puis :

```bash
# 1. Un utilisateur de déploiement (la CD s'y connecte), avec votre clé SSH
adduser --disabled-password --gecos "" deploy
mkdir -p /home/deploy/.ssh && cp ~/.ssh/authorized_keys /home/deploy/.ssh/ && chown -R deploy:deploy /home/deploy/.ssh
chmod 700 /home/deploy/.ssh && chmod 600 /home/deploy/.ssh/authorized_keys

# 2. Docker (moteur + plugin compose)
curl -fsSL https://get.docker.com | sh
usermod -aG docker deploy

# 3. Pare-feu : SSH, HTTP (Let's Encrypt) et HTTPS seulement
ufw allow OpenSSH && ufw allow 80/tcp && ufw allow 443/tcp && ufw --force enable

# 4. Swap de 2 Go : filet de sécurité contre un pic de mémoire (Kafka + 3 JVM sur 4 Go)
fallocate -l 2G /swapfile && chmod 600 /swapfile && mkswap /swapfile && swapon /swapfile
echo '/swapfile none swap sw 0 0' >> /etc/fstab
```

Ensuite, côté DNS, créer les deux enregistrements A et attendre qu'ils répondent (`nslookup n3awen.exemple.ma`).

## B. Premier démarrage (à la main, une fois)

Les images doivent déjà exister sur GHCR : elles sont publiées par la CI au premier merge sur `main` qui suit
l'ajout de ces fichiers. **Rendez ensuite chaque paquet public** (GitHub > votre profil > Packages > `n3awen-core`,
`n3awen-gateway`, `n3awen-notification`, `n3awen-frontend` > Package settings > Change visibility > Public). Sans cela,
le VPS ne peut pas les télécharger.

Connecté en `deploy` :

```bash
git clone https://github.com/youssef-51/n3awen.git ~/n3awen && cd ~/n3awen
cp .env.example .env && chmod 600 .env
```

Modifier `.env` (jamais commité) :

| Variable | Valeur |
|---|---|
| `DOMAIN` | `n3awen.exemple.ma` |
| `GHCR_OWNER` | votre compte GitHub **en minuscules** (`youssef-51`) |
| `POSTGRES_PASSWORD`, `MINIO_ROOT_PASSWORD`, `GRAFANA_ADMIN_PASSWORD` | un mot de passe fort chacun : `openssl rand -base64 24` |
| `MAIL_HOST`, `MAIL_PORT`, `MAIL_USERNAME`, `MAIL_PASSWORD`, `MAIL_FROM` | ceux de votre fournisseur SMTP |
| `SPRING_PROFILES_ACTIVE` | `demo` pour la soutenance (comptes et dons de démonstration, réservation de 1 minute), `prod` pour une base vide |

Les clés JWT (le conteneur tourne avec l'utilisateur `app`, qui doit pouvoir lire la clé privée et personne d'autre) :

```bash
mkdir -p keys
openssl genrsa -out keys/private.pem 2048
openssl rsa -in keys/private.pem -pubout -out keys/public.pem
APP_UID=$(docker run --rm --entrypoint id ghcr.io/youssef-51/n3awen-core:latest -u app)
sudo chown "$APP_UID" keys/private.pem && sudo chmod 400 keys/private.pem
chmod 644 keys/public.pem && chmod 755 keys
```

Démarrer :

```bash
docker compose --env-file .env -f infra/docker-compose.prod.yml up -d
docker compose --env-file .env -f infra/docker-compose.prod.yml ps      # tout doit être « healthy » ou « running »
```

Caddy obtient seul le certificat HTTPS (Let's Encrypt) dès que le DNS répond et que les ports 80 et 443 sont ouverts.
Ouvrir `https://n3awen.exemple.ma`. Avec le profil `demo`, les comptes sont ceux de
[`infra/seed/README.md`](../infra/seed/README.md) : **leurs mots de passe sont publics**, à n'utiliser que pour la démo.

## C. Brancher le déploiement continu

1. Sur votre poste, créer une clé réservée à la CD : `ssh-keygen -t ed25519 -f ci_key -N ""`.
2. Sur le VPS, ajouter `ci_key.pub` dans `/home/deploy/.ssh/authorized_keys`.
3. GitHub > Settings > Environments > **New environment** : `demo`.
4. GitHub > Settings > Secrets and variables > Actions :
   - Secrets : `VPS_HOST` (IP ou nom du VPS), `VPS_USER` (`deploy`), `VPS_SSH_KEY` (contenu complet de `ci_key`).
   - Variables : `DEPLOY_ENABLED` = `true` (variable **de dépôt**, pas de l'environnement) et `DEMO_URL` = `https://n3awen.exemple.ma`
     (le workflow vérifie la page d'accueil et la clé JWT après chaque déploiement).
5. Supprimer `ci_key` de votre poste : le secret GitHub suffit.

À partir de là : un merge qui touche `core-service/`, `api-gateway/`, `notification-service/` ou `frontend/` met à jour
ce seul service ; un merge qui touche `infra/` applique la configuration (`deploy.sh apply`). Aucun secret n'est dans
le dépôt : ils sont dans GitHub (CD) et dans `.env` sur le VPS (application).

## Retour arrière

- **Automatique** : si le conteneur n'est pas « healthy » dans les 4 minutes, `deploy.sh` remet la version précédente,
  affiche les dernières lignes de logs et le job GitHub devient rouge.
- **Manuel**, sur le VPS (`cd ~/n3awen`) :
  ```bash
  bash infra/deploy.sh status                          # versions en service et versions précédentes
  bash infra/deploy.sh rollback core-service           # revient à la version précédente
  bash infra/deploy.sh deploy core-service <SHA>       # ou à n'importe quelle version publiée (SHA complet du commit)
  ```
- Les migrations de base de données (Flyway) ne se défont pas : écrire les migrations de façon compatible avec la version
  précédente du code (ajouter avant de supprimer).

## Supervision (facultative, 8 Go conseillés)

```bash
docker compose --env-file .env -f infra/docker-compose.prod.yml --profile monitoring up -d
```

Grafana et Prometheus n'écoutent que sur `127.0.0.1` du VPS. Depuis votre poste : `ssh -L 3000:localhost:3000 -L 9090:localhost:9090 deploy@<vps>`
puis http://localhost:3000 (utilisateur `admin`, mot de passe `GRAFANA_ADMIN_PASSWORD`). Tableau de bord : voir [`observabilite.md`](observabilite.md).

## Test de charge léger

Sur le VPS : `bash infra/loadtest/run.sh` (environ 2 minutes 30, utilise le compte `amal@demo.ma` du profil `demo`).
20 visiteurs sur la page d'accueil et 10 associations qui cherchent des dons ; k6 vérifie moins de 1 % d'erreurs et un
p95 sous 500 ms (pages publiques) et 800 ms (recherche). Le script affiche ensuite le pic de mémoire de chaque
conteneur (à comparer au `mem_limit` du compose), le tas Java (limite 384 Mo) et le retard des consommateurs Kafka
(colonne `LAG` proche de 0). Un conteneur proche de son plafond, un tas qui ne redescend pas ou un `LAG` qui grandit
sont à corriger avant la soutenance.

## Vérifications avant la soutenance

- `https://<domaine>` répond avec un certificat valide ; `http://` redirige vers `https://`.
- Création d'un compte avec une vraie adresse : l'email de confirmation arrive (sinon `docker compose logs core-service`).
- Récépissé d'une association : le lien `https://files.<domaine>/...` s'ouvre.
- PWA : sur Android, dans Chrome, ouvrir le site > menu > « Installer l'application ». Cela ne marche qu'en HTTPS valide.
- Les 5 scénarios de la démo : GitHub > Actions > e2e > Run workflow, avec `base_url` = `https://<domaine>`
  (profil `demo` obligatoire sur le VPS ; les scénarios créent des dons : relancer `docker compose down -v` puis `up -d` avant la vraie démo si besoin).
- Sauvegarde de la base avant de tout casser : `docker compose --env-file .env -f infra/docker-compose.prod.yml exec -T postgres pg_dump -U n3awen n3awen > sauvegarde.sql`.

## Dépannage

| Symptôme | Piste |
|---|---|
| Pas de HTTPS, erreur de certificat | DNS pas encore propagé ou ports 80/443 fermés : `docker compose logs caddy` |
| `docker compose pull` : `denied` ou `not found` | paquet GHCR encore privé, ou `GHCR_OWNER` avec des majuscules |
| `core-service` redémarre en boucle | `docker compose logs core-service` : clés JWT illisibles (voir `chown` de l'étape B), mot de passe Postgres changé après le premier démarrage (volume existant) |
| Job « Déploiement » rouge, puis version précédente en ligne | c'est le retour arrière : lire les lignes de logs affichées dans le job |
| Test de charge plein de 429 | k6 lancé par l'adresse publique : Caddy remplace `X-Forwarded-For`, utiliser `run.sh` (réseau Docker) |
| Un `docker compose up -d` à la main revient à `latest` | passer par `bash infra/deploy.sh apply`, qui garde les versions de `.deploy/tags.env` |

Après la soutenance, supprimez le VPS chez l'hébergeur pour arrêter la facturation (gardez la sauvegarde SQL).
