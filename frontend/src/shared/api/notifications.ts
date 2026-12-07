import { http } from './http';
import type { Schemas } from './types';

export type NotificationPage = Schemas['NotificationPage'];

/** Mes notifications, plus récentes d'abord : l'association y retrouve les dons arrivés pendant son absence. */
export async function listNotifications(page = 0, size = 20) {
  const { data } = await http.get<NotificationPage>('/notifications', { params: { page, size } });
  return data;
}

/** Nombre de notifications non lues (pastille de l'en-tête). */
export async function getUnreadCount() {
  const { data } = await http.get<{ count: number }>('/notifications/unread-count');
  return data.count;
}

/** Marque une notification comme lue (sans effet si elle l'est déjà). 404 si elle n'est pas à l'utilisateur. */
export async function markNotificationRead(id: string) {
  await http.patch(`/notifications/${id}/read`);
}

export async function markAllNotificationsRead() {
  await http.patch('/notifications/read-all');
}
