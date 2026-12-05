import { http } from './http';
import type { CreateDonationRequest, DonationResponse, Schemas } from './types';

export async function createDonation(body: CreateDonationRequest) {
  const { data } = await http.post<DonationResponse>('/donations', body);
  return data;
}

export type DonationDetail = Schemas['DonationDetail'];
export type DonationType = Schemas['DonationType'];

export interface DonationSearchParams {
  lat: number;
  lng: number;
  radiusKm: number;
  type?: DonationType;
  urgent?: boolean;
  sort?: 'distance' | 'expireAt';
}

/** Dons proches (US-10), rôle ASSOCIATION vérifiée. 403 si le compte n'est pas ACTIVE. */
export async function searchDonations(params: DonationSearchParams) {
  const { data } = await http.get<Schemas['DonationPage']>('/donations', { params });
  return data;
}

/**
 * Détail d'un don (US-11). Sans position, la distance est calculée depuis l'adresse du compte.
 * 403 si l'association n'est pas ACTIVE, 404 si le don n'existe pas ou n'est pas visible.
 */
export async function getDonation(id: string, position?: { lat: number; lng: number }) {
  const { data } = await http.get<DonationDetail>(`/donations/${id}`, { params: position });
  return data;
}
