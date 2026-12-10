import { http } from './http';
import type { Schemas } from './types';

export type Leaderboard = Schemas['Leaderboard'];
export type LeaderboardEntry = Schemas['LeaderboardEntry'];

/**
 * Classement du mois (US-26). scope : « global » (défaut) ou un quartier de la liste ; month : AAAA-MM (défaut : mois
 * en cours). Réservé aux utilisateurs connectés.
 */
export async function getLeaderboard(params: { scope?: string; month?: string }) {
  const { data } = await http.get<Leaderboard>('/leaderboard', { params });
  return data;
}
