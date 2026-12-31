// Test de charge léger (N3W-44) : vérifie que les 3 JVM, Kafka et Postgres tiennent sur le VPS.
//
// À lancer DEPUIS le VPS, dans le réseau Docker, directement sur l'api-gateway (bash infra/loadtest/run.sh).
// Chaque utilisateur simulé envoie un en-tête X-Forwarded-For à lui : la gateway (qui fait confiance à cet en-tête,
// car Caddy le réécrit en production) lui applique donc sa propre limite de 60 requêtes par minute, comme à de
// vrais utilisateurs. Par l'adresse publique https://..., Caddy remplace cet en-tête : tous les utilisateurs
// simulés auraient la même IP et recevraient des 429, ce qui ne mesure plus rien.
//
// Profil : 20 visiteurs sur la page d'accueil + 10 associations qui cherchent des dons, pendant environ 2 minutes.
// Comptes de démonstration (profil demo). Autres comptes : USER_EMAIL et USER_PASSWORD.
import http from 'k6/http';
import { check, sleep } from 'k6';

const BASE = __ENV.BASE_URL || 'http://api-gateway:8080';
const EMAIL = __ENV.USER_EMAIL || 'amal@demo.ma';
const PASSWORD = __ENV.USER_PASSWORD || 'Demo1234!';

export const options = {
  scenarios: {
    visiteurs: {
      executor: 'ramping-vus',
      exec: 'visiteur',
      startVUs: 0,
      stages: [
        { duration: '30s', target: 20 },
        { duration: '60s', target: 20 },
        { duration: '15s', target: 0 },
      ],
    },
    associations: {
      executor: 'constant-vus',
      exec: 'association',
      vus: 10,
      duration: '105s',
    },
  },
  thresholds: {
    http_req_failed: ['rate<0.01'], // moins de 1 % d'erreurs
    checks: ['rate>0.99'],
    'http_req_duration{kind:public}': ['p(95)<500'],
    'http_req_duration{kind:recherche}': ['p(95)<800'],
  },
};

// Une IP différente par utilisateur simulé (voir l'en-tête du fichier)
function headers(token) {
  const h = { 'X-Forwarded-For': `10.77.${Math.floor(__VU / 250)}.${(__VU % 250) + 1}` };
  if (token) h.Authorization = `Bearer ${token}`;
  return { headers: h };
}

export function setup() {
  const res = http.post(
    `${BASE}/api/auth/login`,
    JSON.stringify({ email: EMAIL, password: PASSWORD }),
    { headers: { 'Content-Type': 'application/json', 'X-Forwarded-For': '10.77.255.254' } },
  );
  if (res.status !== 200) {
    throw new Error(`Connexion impossible (${res.status}) pour ${EMAIL} : ${res.body}`);
  }
  return { token: res.json('accessToken') };
}

// Page d'accueil : 3 appels publics, puis 4 s de lecture (45 requêtes par minute et par IP, sous la limite de 60)
export function visiteur() {
  const p = { ...headers(), tags: { kind: 'public' } };
  const responses = http.batch([
    ['GET', `${BASE}/api/public/impact`, null, p],
    ['GET', `${BASE}/api/public/latest-donations`, null, p],
    ['GET', `${BASE}/api/public/quartiers`, null, p],
  ]);
  check(responses, { 'pages publiques 200': (rs) => rs.every((r) => r.status === 200) });
  sleep(4);
}

// Association : recherche autour de Guéliz, notifications, ses réservations
export function association(data) {
  const search = http.get(
    `${BASE}/api/donations?lat=31.634&lng=-8.01&radiusKm=10&size=20`,
    { ...headers(data.token), tags: { kind: 'recherche' } },
  );
  check(search, { 'recherche 200': (r) => r.status === 200 });
  const unread = http.get(`${BASE}/api/notifications/unread-count`, { ...headers(data.token), tags: { kind: 'recherche' } });
  check(unread, { 'notifications 200': (r) => r.status === 200 });
  const mine = http.get(`${BASE}/api/me/reservations`, { ...headers(data.token), tags: { kind: 'recherche' } });
  check(mine, { 'mes réservations 200': (r) => r.status === 200 });
  sleep(4);
}
