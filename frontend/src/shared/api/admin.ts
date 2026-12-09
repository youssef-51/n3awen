import { http } from './http';
import type { Schemas } from './types';

export type AdminAssociation = Schemas['AdminAssociation'];
export type BlockedAssociation = Schemas['BlockedAssociation'];
export type AdminUser = NonNullable<Schemas['AdminUserPage']['content']>[number];
export type ManagedStatus = Schemas['ChangeStatusRequest']['status'];
export type VerificationDecision = Schemas['VerificationDecisionRequest']['decision'];

export async function listAssociationsToValidate() {
  const { data } = await http.get<Schemas['AdminAssociationPage']>('/admin/associations', {
    params: { status: 'PENDING' },
  });
  return data;
}

export async function decideVerification(
  id: string,
  decision: VerificationDecision,
  reason?: string,
) {
  await http.patch(`/admin/associations/${id}/verification`, { decision, reason });
}

/** URL signée du scan, valable 5 minutes. */
export async function getDocumentUrl(id: string) {
  const { data } = await http.get<Schemas['DocumentUrlResponse']>(
    `/admin/associations/${id}/document`,
  );
  return data.url;
}

/** Associations dont les réservations sont bloquées en ce moment (N3W-28). */
export async function listBlockedAssociations() {
  const { data } = await http.get<BlockedAssociation[]>('/admin/associations/blocked');
  return data;
}

/** Lève un blocage avant son terme. */
export async function liftBlock(id: string) {
  await http.delete(`/admin/associations/${id}/block`);
}

export interface UserFilters {
  type?: AdminUser['type'];
  status?: AdminUser['status'];
  page?: number;
}

/** Comptes, filtrés par type et par statut (US-05). */
export async function listUsers({ type, status, page = 0 }: UserFilters) {
  const { data } = await http.get<Schemas['AdminUserPage']>('/admin/users', {
    params: { type, status, page, size: 20 },
  });
  return data;
}

/** Suspend, bannit ou réactive un compte ; le motif est obligatoire pour suspendre ou bannir. */
export async function changeUserStatus(id: string, status: ManagedStatus, reason?: string) {
  await http.patch(`/admin/users/${id}/status`, { status, reason });
}

export type AdminReport = NonNullable<Schemas['ReportPage']['content']>[number];
export type ReportStatus = NonNullable<AdminReport['status']>;
export type ReportDecision = 'ACCEPTED' | 'REJECTED';

/** Signalements, en attente par défaut (US-28). */
export async function listReports({ status, page = 0 }: { status?: ReportStatus; page?: number }) {
  const { data } = await http.get<Schemas['ReportPage']>('/admin/reports', {
    params: { status, page, size: 20 },
  });
  return data;
}

/** Accepte ou rejette un signalement ; ne touche pas au don. */
export async function decideReport(id: string, decision: ReportDecision) {
  await http.patch(`/admin/reports/${id}`, { decision });
}

/** Masque (motif obligatoire), supprime (motif obligatoire) ou rétablit un don. */
export async function changeDonationVisibility(
  id: string,
  change: { hidden: boolean; delete?: boolean; reason?: string },
) {
  await http.patch(`/admin/donations/${id}/visibility`, change);
}
