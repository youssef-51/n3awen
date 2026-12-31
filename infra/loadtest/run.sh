#!/usr/bin/env bash
# Test de charge léger sur le VPS (N3W-44) : k6 (conteneur) contre l'api-gateway, pendant que l'on relève la
# mémoire et le processeur de chaque conteneur ; à la fin : pic de mémoire, tas Java, retard des consommateurs Kafka.
#
#   bash infra/loadtest/run.sh
#
# Variables facultatives : USER_EMAIL, USER_PASSWORD (défaut : compte du profil demo), NETWORK (défaut n3awen-prod_default).
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
NETWORK="${NETWORK:-n3awen-prod_default}"
SAMPLES="$(mktemp)"
dc() { docker compose --env-file "$ROOT/.env" -f "$ROOT/infra/docker-compose.prod.yml" "$@"; }

echo "== Relevé de la mémoire toutes les 5 s (fichier $SAMPLES)"
( while true; do
    docker stats --no-stream --format '{{.Name}} {{.MemUsage}} {{.CPUPerc}}' >>"$SAMPLES" 2>/dev/null || true
    sleep 5
  done ) &
SAMPLER=$!
trap 'kill "$SAMPLER" 2>/dev/null || true' EXIT

echo "== Test k6 (environ 2 minutes 15)"
set +e
docker run --rm -i --network "$NETWORK" \
  -e BASE_URL="${BASE_URL:-http://api-gateway:8080}" \
  -e USER_EMAIL="${USER_EMAIL:-amal@demo.ma}" -e USER_PASSWORD="${USER_PASSWORD:-Demo1234!}" \
  -v "$ROOT/infra/loadtest:/scripts:ro" grafana/k6:latest run /scripts/smoke.js
K6_RC=$?
set -e
kill "$SAMPLER" 2>/dev/null || true

echo
echo "== Pic de mémoire par conteneur (plafond : mem_limit du compose)"
awk '{
  v=$2; unit=v; gsub(/[0-9.]/,"",unit); gsub(/[A-Za-z]/,"",v)
  m=(unit=="GiB")?v*1024:(unit=="KiB")?v/1024:v
  if (m>max[$1]) max[$1]=m
} END { for (n in max) printf "  %-40s %7.0f Mo\n", n, max[n] }' "$SAMPLES" | sort
echo
echo "== Tas Java en ce moment (limite -Xmx384m)"
for entry in core-service:8081 api-gateway:8080 notification-service:8082; do
  svc="${entry%%:*}"; port="${entry##*:}"
  # /actuator/prometheus est ouvert sur les trois services (la gateway refuse /actuator/metrics sans jeton)
  used="$(dc exec -T "$svc" wget -qO- "http://localhost:$port/actuator/prometheus" 2>/dev/null \
    | awk '/^jvm_memory_used_bytes\{/ && /area="heap"/ { s += $NF } END { if (NR > 0 && s > 0) printf "%.0f", s }' || true)"
  if [ -n "$used" ]; then awk -v s="$svc" -v b="$used" 'BEGIN { printf "  %-22s %6.0f Mo\n", s, b/1048576 }'; else echo "  $svc : mesure indisponible"; fi
done
echo
echo "== Retard des consommateurs Kafka (colonne LAG : proche de 0 = à jour)"
dc exec -T kafka /opt/kafka/bin/kafka-consumer-groups.sh --bootstrap-server kafka:29092 --describe --all-groups 2>/dev/null \
  || echo "  (impossible de lire Kafka)"
echo
echo "== Conteneurs"
dc ps --format 'table {{.Service}}\t{{.Status}}'

if [ "$K6_RC" -eq 0 ]; then echo "RÉSULTAT : seuils respectés"; else echo "RÉSULTAT : un seuil n'est pas respecté (voir k6 ci-dessus)"; fi
exit "$K6_RC"
