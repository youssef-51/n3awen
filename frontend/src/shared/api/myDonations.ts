import { http } from './http';
import type { Schemas } from './types';

export type MyDonation = Schemas['MyDonation'];
export type CollectResult = Schemas['CollectResponse'];

/** « Mes dons » du donateur connecté, du plus récent au plus ancien (première version de US-14). */
export async function listMyDonations(page = 0, size = 20) {
  const { data } = await http.get<Schemas['MyDonationPage']>('/me/donations', {
    params: { page, size },
  });
  return data;
}

/**
 * Confirme la collecte avec le code à 6 chiffres dicté par l'association (US-18).
 * Erreurs : 422 INVALID_PICKUP_CODE (details.attemptsLeft), 429 PICKUP_CODE_LOCKED (details.lockedUntil),
 * 409 RESERVATION_EXPIRED / RESERVATION_NOT_ACTIVE.
 */
export async function collectReservation(reservationId: string, code: string) {
  const { data } = await http.post<CollectResult>(`/reservations/${reservationId}/collect`, {
    code,
  });
  return data;
}

/**
 * Confirme la collecte avec le jeton lu dans le QR code de l'association (US-19). Mêmes règles et même compteur
 * d'essais que le code ; en plus, 422 INVALID_QR_TOKEN pour un QR falsifié ou d'une autre réservation.
 */
export async function collectReservationByQr(reservationId: string, qrToken: string) {
  const { data } = await http.post<CollectResult>(`/reservations/${reservationId}/collect`, {
    qrToken,
  });
  return data;
}
