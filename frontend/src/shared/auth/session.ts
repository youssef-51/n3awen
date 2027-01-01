import { create } from 'zustand';
import { refresh } from '../api/auth';
import { setAccessToken, setRefresher } from '../api/http';
import type { TokenResponse, UserType } from '../api/types';

type AccountStatus = NonNullable<TokenResponse['status']>;

/**
 * Session : le jeton d'accès reste en mémoire uniquement (pas de localStorage : protège contre le vol par XSS).
 * Le refresh token, lui, est dans un cookie HttpOnly que le JavaScript ne peut pas lire : il sert à rétablir la
 * session après un rechargement de page (restoreSession) et à renouveler le jeton avant son expiration.
 */
interface SessionState {
  accessToken: string | null;
  role: UserType | null;
  /** Statut du compte à la connexion (une association PENDING n'a accès qu'à son dossier). */
  status: AccountStatus | null;
  signIn: (tokens: TokenResponse) => void;
  signOut: () => void;
}

/** On renouvelle quand il reste 20 % de la durée du jeton (15 min → à 12 min), jamais plus souvent que toutes les 5 s. */
const RENEW_AT = 0.8;
const MIN_DELAY_MS = 5_000;
/** Au démarrage, un serveur qui ne répond pas ne doit pas bloquer l'affichage de l'application. */
const RESTORE_TIMEOUT_MS = 8_000;

let renewTimer: ReturnType<typeof setTimeout> | undefined;

export const useSession = create<SessionState>((set) => ({
  accessToken: null,
  role: null,
  status: null,
  signIn: (tokens) => {
    setAccessToken(tokens.accessToken ?? null);
    set({
      accessToken: tokens.accessToken ?? null,
      role: tokens.role ?? null,
      status: tokens.status ?? null,
    });
    scheduleRenewal(tokens.expiresInSeconds);
  },
  signOut: () => {
    clearTimeout(renewTimer);
    setAccessToken(null);
    set({ accessToken: null, role: null, status: null });
  },
}));

function scheduleRenewal(expiresInSeconds: number | undefined) {
  clearTimeout(renewTimer);
  if (!Number.isFinite(expiresInSeconds)) return;
  const delay = Math.max(expiresInSeconds! * 1000 * RENEW_AT, MIN_DELAY_MS);
  renewTimer = setTimeout(() => void renewSession(), delay);
}

/**
 * Le refresh token tourne à chaque usage et un jeton rejoué révoque toutes les sessions : deux onglets ne doivent
 * jamais l'envoyer en même temps. Le verrou du navigateur les met en file (le second envoie alors le cookie déjà renouvelé).
 */
function withCrossTabLock<T>(task: () => Promise<T>): Promise<T> {
  const locks = typeof navigator === 'undefined' ? undefined : navigator.locks;
  return locks ? locks.request('n3awen-refresh', task) : task();
}

/** Renouvelle la session ; renvoie le nouveau jeton d'accès, ou null (et ferme la session) si le serveur refuse. */
async function renewSession(timeoutMs?: number): Promise<string | null> {
  try {
    const tokens = await withCrossTabLock(() => refresh(timeoutMs));
    useSession.getState().signIn(tokens);
    return tokens.accessToken ?? null;
  } catch (error) {
    // 401 : cookie absent, expiré ou révoqué. Une coupure réseau ne doit pas déconnecter : la session tient encore
    // jusqu'à l'expiration du jeton, et le prochain 401 retentera.
    const refused = (error as { response?: { status?: number } })?.response?.status === 401;
    if (refused) useSession.getState().signOut();
    return null;
  }
}

setRefresher(() => renewSession());

/** Au démarrage de l'application : rétablit la session grâce au cookie, si l'utilisateur en a un. Ne lève jamais. */
export async function restoreSession() {
  await renewSession(RESTORE_TIMEOUT_MS);
}
