import { http } from './http';
import type { Schemas } from './types';

export type AdminAssociation = Schemas['AdminAssociation'];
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
