import { http } from './http';
import type { Schemas } from './types';

export type PendingDispute = Schemas['PendingDispute'];

/**
 * L'association conteste une non-collecte (« j'étais sur place », N3W-51). Le motif est facultatif.
 * Erreurs 409 : DISPUTE_NOT_ALLOWED, DISPUTE_WINDOW_CLOSED, DISPUTE_ALREADY_FILED.
 */
export async function openDispute(reservationId: string, reason?: string) {
  await http.post(`/reservations/${reservationId}/dispute`, { reason: reason?.trim() || null });
}

/** Le donateur confirme (true) ou refuse (false). Erreurs 409 : NO_PENDING_DISPUTE, DISPUTE_DONATION_TAKEN. */
export async function answerDispute(reservationId: string, confirm: boolean) {
  await http.post(`/reservations/${reservationId}/dispute/respond`, { confirm });
}

/** Réclamations en attente, les plus anciennes d'abord (administrateur). */
export async function listPendingDisputes(page = 0, size = 20) {
  const { data } = await http.get<Schemas['PendingDisputePage']>('/admin/disputes', {
    params: { page, size },
  });
  return data;
}

/** Un administrateur tranche : accept = true donne raison à l'association. */
export async function resolveDispute(reservationId: string, accept: boolean) {
  await http.post(`/admin/disputes/${reservationId}/resolve`, { accept });
}
