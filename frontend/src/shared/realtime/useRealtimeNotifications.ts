import { useEffect } from 'react';
import { Client } from '@stomp/stompjs';
import { useQueryClient } from '@tanstack/react-query';
import { listNotifications } from '../api/notifications';
import { useSession } from '../auth/session';
import { useToasts } from './toastStore';

/** Message poussé par notification-service sur /user/queue/notifications. */
export interface NotificationPush {
  id: string;
  type: string;
  donationId: string;
  donationTitle: string;
  distanceM: number | null;
  donationCreatedAt?: string;
}

const HEARTBEAT_MS = 10_000;
const RECONNECT_MS = 5_000;
const LAST_SEEN_PREFIX = 'n3awen.notifications.lastSeen.';

function brokerUrl() {
  return `${window.location.protocol === 'https:' ? 'wss' : 'ws'}://${window.location.host}/ws`;
}

/** Identifiant de l'utilisateur (claim « sub » du JWT) ; sert seulement à ranger la date de dernière visite. */
function userKey(token: string | null) {
  try {
    const payload = JSON.parse(atob(token!.split('.')[1].replace(/-/g, '+').replace(/_/g, '/')));
    return String(payload.sub);
  } catch {
    return 'anonymous';
  }
}

function readLastSeen(key: string) {
  try {
    return Number(window.localStorage.getItem(LAST_SEEN_PREFIX + key)) || 0;
  } catch {
    return 0;
  }
}

function writeLastSeen(key: string, at: number) {
  try {
    window.localStorage.setItem(LAST_SEEN_PREFIX + key, String(at));
  } catch {
    // stockage indisponible (navigation privée) : on annoncera simplement un peu plus de dons manqués
  }
}

/**
 * Temps réel pour une association connectée (US-21) : connexion STOMP sur /ws avec le JWT, alerte à chaque
 * nouveau don proche (/user/queue/notifications), mise à jour des cartes (/topic/donations), et rattrapage des
 * dons arrivés pendant que l'association était hors ligne (GET /api/notifications).
 * La reconnexion automatique reprend avec le jeton de session courant.
 */
export function useRealtimeNotifications() {
  const queryClient = useQueryClient();
  const loggedIn = useSession((s) => s.accessToken !== null);
  const role = useSession((s) => s.role);
  const addToast = useToasts((s) => s.add);

  useEffect(() => {
    if (!loggedIn || role !== 'ASSOCIATION') {
      return;
    }
    const key = userKey(useSession.getState().accessToken);

    const client: Client = new Client({
      brokerURL: brokerUrl(),
      reconnectDelay: RECONNECT_MS,
      heartbeatIncoming: HEARTBEAT_MS,
      heartbeatOutgoing: HEARTBEAT_MS,
      // Appelé avant chaque (re)connexion : le jeton peut avoir été renouvelé depuis la précédente.
      beforeConnect: () => {
        client.connectHeaders = {
          Authorization: `Bearer ${useSession.getState().accessToken ?? ''}`,
        };
      },
      onConnect: () => {
        client.subscribe('/user/queue/notifications', (message) => {
          const push = JSON.parse(message.body) as NotificationPush;
          if (import.meta.env.DEV && push.donationCreatedAt) {
            const delay = Date.now() - Date.parse(push.donationCreatedAt);
            console.info(`[realtime] nouveau don reçu ${delay} ms après sa publication`);
          }
          addToast({
            id: push.id,
            kind: 'donation',
            donationId: push.donationId,
            title: push.donationTitle,
            distanceM: push.distanceM ?? null,
          });
          writeLastSeen(key, Date.now());
          void queryClient.invalidateQueries({ queryKey: ['donations'] });
        });
        client.subscribe('/topic/donations', () => {
          void queryClient.invalidateQueries({ queryKey: ['donations'] });
        });
        void catchUp(key);
      },
    });

    async function catchUp(storageKey: string) {
      const lastSeen = readLastSeen(storageKey);
      const connectedAt = Date.now();
      try {
        const page = await listNotifications(0, 20);
        const missed = (page.content ?? []).filter(
          (n) =>
            n.type === 'donation.created' && !n.read && Date.parse(n.createdAt ?? '') > lastSeen,
        );
        if (missed.length > 0) {
          addToast({ id: `missed-${connectedAt}`, kind: 'missed', count: missed.length });
        }
        void queryClient.invalidateQueries({ queryKey: ['donations'] });
      } catch {
        // pas de rattrapage possible maintenant : les alertes en direct continuent de fonctionner
      }
      writeLastSeen(storageKey, connectedAt);
    }

    client.activate();
    return () => {
      void client.deactivate();
    };
  }, [loggedIn, role, queryClient, addToast]);
}
