import { http } from './http';
import type { CreateDonationRequest, DonationResponse } from './types';

export async function createDonation(body: CreateDonationRequest) {
  const { data } = await http.post<DonationResponse>('/donations', body);
  return data;
}
