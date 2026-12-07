import { http } from './http';
import type { Schemas } from './types';

export type MyReservation = Schemas['MyReservation'];

/** « Mes collectes » de l'association connectée, de la plus récente à la plus ancienne (US-14). */
export async function listMyReservations(page = 0, size = 20) {
  const { data } = await http.get<Schemas['MyReservationPage']>('/me/reservations', {
    params: { page, size },
  });
  return data;
}
