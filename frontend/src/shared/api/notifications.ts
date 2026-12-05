import { http } from './http';
import type { Schemas } from './types';

export type NotificationPage = Schemas['NotificationPage'];

/** Mes notifications, plus récentes d'abord : l'association y retrouve les dons arrivés pendant son absence. */
export async function listNotifications(page = 0, size = 20) {
  const { data } = await http.get<NotificationPage>('/notifications', { params: { page, size } });
  return data;
}
