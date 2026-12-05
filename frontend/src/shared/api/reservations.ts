import { http } from './http';
import type { Schemas } from './types';

export type Reservation = Schemas['ReservationResponse'];

/**
 * Réserve un don (US-15). La même Idempotency-Key renvoie la même réservation : un double clic ou un nouvel
 * essai après une coupure réseau ne réserve jamais deux fois. Le code de collecte n'est dans la réponse
 * qu'à la création (201).
 */
export async function reserveDonation(donationId: string, idempotencyKey: string) {
  const { data } = await http.post<Reservation>(`/donations/${donationId}/reservations`, null, {
    headers: { 'Idempotency-Key': idempotencyKey },
  });
  return data;
}

/** « Ma réservation » : statut et heure d'expiration (jamais le code). */
export async function getReservation(id: string) {
  const { data } = await http.get<Reservation>(`/reservations/${id}`);
  return data;
}
