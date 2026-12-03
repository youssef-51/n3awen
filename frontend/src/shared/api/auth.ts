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
