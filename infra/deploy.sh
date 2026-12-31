#!/usr/bin/env bash
# Déploiement sur le VPS, avec retour automatique à la version précédente (N3W-44).
#
#   bash infra/deploy.sh deploy <service> <tag>   met <service> à la version <tag>, attend qu'il soit en bonne santé ;
#                                                 sinon revient à la version précédente et sort en erreur
#   bash infra/deploy.sh rollback <service>       revient à la version précédente (ordre manuel)
#   bash infra/deploy.sh apply                    applique le compose (changement de configuration), sans changer de version
#   bash infra/deploy.sh status                   versions en service et état des conteneurs
#
# <service> : core-service | api-gateway | notification-service | caddy (l'image du frontend)
# <tag>     : le SHA du commit (c'est ce que pousse la CD), ou latest
#
# Les versions en service sont gardées dans .deploy/tags.env (elles priment sur celles de .env) ; la version
# d'avant, dans .deploy/previous.env. Un verrou empêche deux déploiements en même temps.
#
# Variables facultatives : ENV_FILE (défaut : .env), HEALTH_TIMEOUT (secondes, défaut 240), SETTLE (secondes, défaut 10).
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
COMPOSE_FILE="$ROOT/infra/docker-compose.prod.yml"
ENV_FILE="${ENV_FILE:-$ROOT/.env}"
STATE_DIR="${DEPLOY_STATE_DIR:-$ROOT/.deploy}"
TAGS_FILE="$STATE_DIR/tags.env"
PREV_FILE="$STATE_DIR/previous.env"
HEALTH_TIMEOUT="${HEALTH_TIMEOUT:-240}"
SETTLE="${SETTLE:-10}"
DOCKER="${DOCKER:-docker}"

log() { printf '[deploy %s] %s\n' "$(date +%H:%M:%S)" "$*"; }
die() { log "ERREUR : $*" >&2; exit 1; }

# Nom de la variable de version (docker-compose.prod.yml) pour un service
tag_var() {
  case "$1" in
    core-service) echo CORE_TAG ;;
    api-gateway) echo GATEWAY_TAG ;;
    notification-service) echo NOTIFICATION_TAG ;;
    caddy) echo FRONTEND_TAG ;;
    *) die "service inconnu : $1 (core-service, api-gateway, notification-service ou caddy)" ;;
  esac
}

get_tag() { # fichier variable -> valeur (vide si absente)
  [ -f "$1" ] || return 0
  sed -n "s/^$2=//p" "$1" | tail -n1
}

set_tag() { # fichier variable valeur
  local tmp
  tmp="$(mktemp)"
  [ -f "$1" ] && grep -v "^$2=" "$1" >"$tmp" || true
  echo "$2=$3" >>"$tmp"
  mv "$tmp" "$1"
}

# docker compose avec les versions en service (variables d'environnement > fichier .env)
dc() {
  (
    set -a
    # shellcheck disable=SC1090
    [ -f "$TAGS_FILE" ] && . "$TAGS_FILE"
    set +a
    exec "$DOCKER" compose --env-file "$ENV_FILE" -f "$COMPOSE_FILE" "$@"
  )
}

# Attend que le conteneur du service soit sain. Sans HEALTHCHECK dans l'image (le frontend), il suffit qu'il reste
# « running » SETTLE secondes de suite.
wait_healthy() {
  local service=$1 deadline=$((SECONDS + HEALTH_TIMEOUT)) cid status
  while ((SECONDS < deadline)); do
    cid="$(dc ps -q "$service" | head -n1)"
    if [ -n "$cid" ]; then
      status="$("$DOCKER" inspect -f '{{if .State.Health}}{{.State.Health.Status}}{{else}}{{.State.Status}}{{end}}' "$cid" 2>/dev/null || echo absent)"
      case "$status" in
        healthy) return 0 ;;
        running)
          sleep "$SETTLE"
          status="$("$DOCKER" inspect -f '{{if .State.Health}}{{.State.Health.Status}}{{else}}{{.State.Status}}{{end}}' "$cid" 2>/dev/null || echo absent)"
          [ "$status" = running ] && return 0
          ;;
        unhealthy | exited | dead | restarting) return 1 ;;
      esac
    fi
    sleep 3
  done
  return 1
}

deploy() {
  local service=${1:-} tag=${2:-}
  [ -n "$service" ] && [ -n "$tag" ] || die "usage : deploy.sh deploy <service> <tag>"
  [[ $tag =~ ^[A-Za-z0-9_][A-Za-z0-9_.-]{0,127}$ ]] || die "version invalide : $tag"
  local var current backup
  var="$(tag_var "$service")"
  current="$(get_tag "$TAGS_FILE" "$var")"
  current="${current:-$(get_tag "$ENV_FILE" "$var")}"
  current="${current:-latest}"

  backup="$(mktemp)"
  if [ -f "$TAGS_FILE" ]; then cp "$TAGS_FILE" "$backup"; else : >"$backup"; fi

  log "$service : $current -> $tag"
  set_tag "$TAGS_FILE" "$var" "$tag"
  if ! dc pull "$service"; then
    cp "$backup" "$TAGS_FILE"
    die "image introuvable pour $service:$tag (rien n'a été changé)"
  fi

  dc up -d --no-deps "$service" || true
  if wait_healthy "$service"; then
    [ "$current" = "$tag" ] || set_tag "$PREV_FILE" "$var" "$current"
    "$DOCKER" image prune -f >/dev/null || true
    log "OK : $service est en service en version $tag"
    return 0
  fi

  log "ÉCHEC : $service n'est pas en bonne santé en version $tag. Dernières lignes :"
  dc logs --tail 40 "$service" || true
  log "Retour à la version $current"
  cp "$backup" "$TAGS_FILE"
  dc up -d --no-deps "$service" || true
  if wait_healthy "$service"; then
    die "version $tag refusée, $service est revenu en version $current"
  fi
  die "version $tag refusée ET $service ne redémarre pas en version $current : voir « docker compose logs $service »"
}

rollback() {
  local service=${1:-}
  [ -n "$service" ] || die "usage : deploy.sh rollback <service>"
  local previous
  previous="$(get_tag "$PREV_FILE" "$(tag_var "$service")")"
  [ -n "$previous" ] || die "aucune version précédente connue pour $service"
  deploy "$service" "$previous"
}

apply() {
  log "Application de la configuration (docker compose up -d)"
  dc up -d --remove-orphans --wait --wait-timeout "$HEALTH_TIMEOUT"
  log "OK"
}

status() {
  log "Versions en service (.deploy/tags.env) :"
  if [ -s "$TAGS_FILE" ]; then sed 's/^/  /' "$TAGS_FILE"; else echo "  (aucune : versions de .env)"; fi
  log "Version précédente (retour arrière possible) :"
  if [ -s "$PREV_FILE" ]; then sed 's/^/  /' "$PREV_FILE"; else echo "  (aucune)"; fi
  dc ps
}

main() {
  local command=${1:-}
  shift || true
  [ -f "$ENV_FILE" ] || die "fichier d'environnement introuvable : $ENV_FILE"
  mkdir -p "$STATE_DIR"
  # Un seul déploiement à la fois (les 4 services peuvent être livrés ensemble par la CD)
  exec 9>"$STATE_DIR/lock"
  flock -w 900 9 || die "un autre déploiement dure depuis plus de 15 minutes"
  case "$command" in
    deploy) deploy "$@" ;;
    rollback) rollback "$@" ;;
    apply) apply ;;
    status) status ;;
    *) die "commande inconnue : « $command ». Voir l'en-tête de infra/deploy.sh" ;;
  esac
}

main "$@"
