import { http } from './http';
import type { Schemas } from './types';

export type VerificationStatusResponse = Schemas['VerificationStatusResponse'];

export async function getVerification() {
  const { data } = await http.get<VerificationStatusResponse>('/associations/me/verification');
  return data;
}

/** Multipart : champs texte + fichier `document`. */
export async function submitVerification(form: FormData) {
  const { data } = await http.post<VerificationStatusResponse>(
    '/associations/me/verification',
    form,
  );
  return data;
}
