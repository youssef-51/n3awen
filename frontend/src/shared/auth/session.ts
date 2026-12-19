import { create } from 'zustand';
import { setAccessToken } from '../api/http';
import type { TokenResponse, UserType } from '../api/types';

type AccountStatus = NonNullable<TokenResponse['status']>;

/**
 * Session en mémoire uniquement (pas de localStorage : protège le token contre le vol par XSS).
 * Conséquence : un rechargement de page déconnecte, tant que le refresh par cookie HttpOnly n'est pas en place.
 */
interface SessionState {
  accessToken: string | null;
  refreshToken: string | null;
  role: UserType | null;
  /** Statut du compte à la connexion (une association PENDING n'a accès qu'à son dossier). */
  status: AccountStatus | null;
  signIn: (tokens: TokenResponse) => void;
  signOut: () => void;
}

export const useSession = create<SessionState>((set) => ({
  accessToken: null,
  refreshToken: null,
  role: null,
  status: null,
  signIn: (tokens) => {
    setAccessToken(tokens.accessToken ?? null);
    set({
      accessToken: tokens.accessToken ?? null,
      refreshToken: tokens.refreshToken ?? null,
      role: tokens.role ?? null,
      status: tokens.status ?? null,
    });
  },
  signOut: () => {
    setAccessToken(null);
    set({ accessToken: null, refreshToken: null, role: null, status: null });
  },
}));
