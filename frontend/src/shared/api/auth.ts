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

export async function logout(refreshToken: string) {
  await http.post('/auth/logout', { refreshToken });
}

/** Demande un nouveau lien de confirmation. Même réponse (204) que l'adresse existe ou non. */
export async function resendConfirmation(email: string) {
  await http.post('/auth/resend-confirmation', { email });
}

/** Lien reçu par email à l'inscription. Le jeton ne sert qu'une fois (erreur 401 INVALID_TOKEN sinon). */
export async function confirmEmail(token: string) {
  await http.get('/auth/confirm-email', { params: { token } });
}
