import { useRealtimeNotifications } from './useRealtimeNotifications';

/** Ouvre la connexion temps réel d'une association connectée. N'affiche rien : les alertes sont dans <Toasts />. */
export default function RealtimeNotifications() {
  useRealtimeNotifications();
  return null;
}
