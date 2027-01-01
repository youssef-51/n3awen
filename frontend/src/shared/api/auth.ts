import { http } from './http';
import type { LoginRequest, RegisterRequest, TokenResponse } from './types';

export async function register(body: RegisterRequest) {
  const { data } = await http.post('/auth/register', body);
  return data as { id: string; status: string; message: string };
}

export async function login(body: LoginRequest) {
  const { data } = await http.post<TokenResponse>('/auth/login', body);
  return data;
}

/** Révoque le refresh token (cookie HttpOnly, envoyé par le navigateur) et efface le cookie. */
export async function logout() {
  await http.post('/auth/logout');
}

/**
 * Renouvelle la session à partir du cookie de refresh token (rotation : le serveur pose le suivant).
 * 401 si le cookie est absent, expiré ou déjà utilisé.
 */
export async function refresh(timeoutMs?: number) {
  const { data } = await http.post<TokenResponse>('/auth/refresh', null, { timeout: timeoutMs });
  return data;
}

/** Demande un nouveau lien de confirmation. Même réponse (204) que l'adresse existe ou non. */
export async function resendConfirmation(email: string) {
  await http.post('/auth/resend-confirmation', { email });
}

/** Mot de passe oublié : 204 que l'adresse ait un compte ou non. Un lien par minute au maximum. */
export async function forgotPassword(email: string) {
  await http.post('/auth/forgot-password', { email });
}

/** Nouveau mot de passe avec le lien reçu par email (401 INVALID_TOKEN s'il est expiré ou déjà utilisé). */
export async function resetPassword(token: string, newPassword: string) {
  await http.post('/auth/reset-password', { token, newPassword });
}

/**
 * Changement depuis le profil. Les autres appareils sont déconnectés ; la réponse est la nouvelle session de
 * celui-ci (400 CURRENT_PASSWORD_INVALID si l'ancien mot de passe est faux).
 */
export async function changePassword(currentPassword: string, newPassword: string) {
  const { data } = await http.post<TokenResponse>('/users/me/password', {
    currentPassword,
    newPassword,
  });
  return data;
}

/** Lien reçu par email à l'inscription. Le jeton ne sert qu'une fois (erreur 401 INVALID_TOKEN sinon). */
export async function confirmEmail(token: string) {
  await http.get('/auth/confirm-email', { params: { token } });
}
