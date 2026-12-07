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

/**
 * QR code de collecte (US-19) : PNG réservé à l'association, lu avec son jeton d'accès (une <img src> ne peut pas
 * envoyer d'en-tête Authorization), donc récupéré en blob puis affiché par une URL locale.
 * Erreurs : 404 RESERVATION_NOT_FOUND, 409 RESERVATION_NOT_ACTIVE / RESERVATION_EXPIRED.
 */
export async function getReservationQr(id: string) {
  const { data } = await http.get<Blob>(`/reservations/${id}/qr`, { responseType: 'blob' });
  return data;
}

/**
 * Annule une réservation (US-20), par l'association qui l'a faite ou par le donateur du don. Le don redevient
 * disponible. 409 si elle n'est plus active ou si son délai est écoulé (le serveur la libère alors lui-même).
 */
export async function cancelReservation(id: string) {
  await http.delete(`/reservations/${id}`);
}
