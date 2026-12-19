import type { TokenResponse, UserType } from '../api/types';

type AccountStatus = TokenResponse['status'];

const LANDING_BY_ROLE: Record<UserType, string> = {
  DONOR: '/donations/new',
  ASSOCIATION: '/association/verification',
  ADMIN: '/admin/associations',
};

/**
 * Page d'un utilisateur connecté : celle où la connexion l'envoie, et où le logo N3awen le ramène.
 * Une association approuvée (ACTIVE) arrive sur la carte des dons ; avant son approbation, sur son dossier.
 */
export function landingPath(
  role: UserType | null | undefined,
  status: AccountStatus | null | undefined,
) {
  if (role === 'ASSOCIATION' && status === 'ACTIVE') return '/donations';
  return LANDING_BY_ROLE[role ?? 'DONOR'];
}
