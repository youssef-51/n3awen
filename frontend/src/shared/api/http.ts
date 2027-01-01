import axios, { type InternalAxiosRequestConfig } from 'axios';
import { syncServerClock } from '../time/serverClock';

/**
 * Client HTTP commun. Les URL sont relatives (/api/...) :
 * Vite (en dev) ou Caddy (en prod) route vers le bon service.
 */
export const http = axios.create({ baseURL: '/api' });

let accessToken: string | null = null;

export function setAccessToken(token: string | null) {
  accessToken = token;
}

/**
 * Renouvelle la session et renvoie le nouveau jeton d'accès, ou null si elle ne peut pas l'être (enregistré par
 * shared/auth/session.ts, qui connaît le store). Ici seulement un crochet, pour ne pas faire dépendre ce module du store.
 */
type Refresher = () => Promise<string | null>;
let refresher: Refresher | null = null;
let inflight: Promise<string | null> | null = null;

export function setRefresher(fn: Refresher | null) {
  refresher = fn;
}

/** Un seul renouvellement à la fois : dix requêtes qui reçoivent 401 ensemble attendent le même. */
function refreshOnce() {
  inflight ??= refresher!().finally(() => {
    inflight = null;
  });
  return inflight;
}

type RetriableConfig = InternalAxiosRequestConfig & { _retried?: boolean };

http.interceptors.request.use((config) => {
  if (accessToken) {
    config.headers.Authorization = `Bearer ${accessToken}`;
  }
  return config;
});

// Heure du serveur (en-tête X-Server-Time) : réponses réussies comme erreurs (409, 429…).
const sentAt = new WeakMap<InternalAxiosRequestConfig, number>();

http.interceptors.request.use((config) => {
  sentAt.set(config, Date.now());
  return config;
});

http.interceptors.response.use(
  (response) => {
    syncServerClock(
      response.headers['x-server-time'],
      sentAt.get(response.config) ?? Date.now(),
      Date.now(),
    );
    return response;
  },
  async (error) => {
    const response = error?.response;
    if (response) {
      syncServerClock(
        response.headers?.['x-server-time'],
        sentAt.get(response.config) ?? Date.now(),
        Date.now(),
      );
    }
    // Jeton d'accès expiré : on renouvelle la session et on rejoue la requête une seule fois. Les appels /auth/*
    // (connexion, renouvellement, déconnexion) ne sont jamais rejoués : leur 401 est une vraie réponse.
    const config = error?.config as RetriableConfig | undefined;
    if (
      response?.status === 401 &&
      config &&
      !config._retried &&
      !config.url?.startsWith('/auth/') &&
      accessToken &&
      refresher
    ) {
      config._retried = true;
      if (await refreshOnce()) {
        return http.request(config); // l'intercepteur de requête remet le nouveau jeton
      }
    }
    return Promise.reject(error);
  },
);
