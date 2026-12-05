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
  (error) => {
    const response = error?.response;
    if (response) {
      syncServerClock(
        response.headers?.['x-server-time'],
        sentAt.get(response.config) ?? Date.now(),
        Date.now(),
      );
    }
    return Promise.reject(error);
  },
);
