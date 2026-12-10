import { http } from './http';

/** Quartiers de Marrakech proposés à l'inscription et dans le profil (N3W-68), les 5 pilotes d'abord. Sans authentification. */
export async function getQuartiers() {
  const { data } = await http.get<string[]>('/public/quartiers');
  return data;
}
