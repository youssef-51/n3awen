import { http } from './http';
import type { Schemas } from './types';

export type ReportRequest = Schemas['ReportRequest'];
export type ReportReason = ReportRequest['reason'];

/** Signale un don (US-28). Un signalement par compte et par don ; à 3 associations, le don est masqué. */
export async function reportDonation(donationId: string, body: ReportRequest) {
  await http.post(`/donations/${donationId}/reports`, body);
}
