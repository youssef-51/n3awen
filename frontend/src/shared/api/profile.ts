import { http } from './http';
import type { Schemas } from './types';

export type UserProfile = Schemas['UserProfile'];
export type UpdateProfileRequest = Schemas['UpdateProfileRequest'];
export type PhotoUploadResponse = Schemas['PhotoUploadResponse'];

/** Mon profil (US-04) : informations, photo, points, badges, consentement de géolocalisation. */
export async function getProfile() {
  const { data } = await http.get<UserProfile>('/users/me');
  return data;
}

/** Modifie mon profil. Champ absent = inchangé ; chaîne vide = effacer téléphone, quartier ou adresse. */
export async function updateProfile(body: UpdateProfileRequest) {
  const { data } = await http.patch<UserProfile>('/users/me', body);
  return data;
}

/** Supprime mon compte (US-06) : données anonymisées, dons et réservations en cours annulés. Définitif. */
export async function deleteAccount() {
  await http.delete('/users/me');
}

/** Envoie la photo de profil : le serveur la vérifie, la réencode et renvoie la clé à joindre via updateProfile. */
export async function uploadProfilePhoto(file: File) {
  const form = new FormData();
  form.append('file', file);
  const { data } = await http.post<PhotoUploadResponse>('/users/me/photo', form);
  return data;
}
