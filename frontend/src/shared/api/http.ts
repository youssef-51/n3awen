import axios from 'axios';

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
