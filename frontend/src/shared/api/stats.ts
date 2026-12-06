import { http } from './http';
import type { Schemas } from './types';

export type MyStats = Schemas['MyStats'];
export type AdminStats = Schemas['AdminStats'];
export type PublicImpact = Schemas['PublicImpact'];

/** Impact du donateur ou de l'association connectés (US-27). 403 pour un admin. */
export async function getMyStats() {
  const { data } = await http.get<MyStats>('/me/stats');
  return data;
}

/** Statistiques de la plateforme (ADMIN). Dates AAAA-MM-JJ incluses ; par défaut les 30 derniers jours. */
export async function getAdminStats(params?: { from?: string; to?: string }) {
  const { data } = await http.get<AdminStats>('/admin/stats', { params });
  return data;
}

/** Compteurs cumulés de la page d'accueil, sans authentification. */
export async function getPublicImpact() {
  const { data } = await http.get<PublicImpact>('/public/impact');
  return data;
}
