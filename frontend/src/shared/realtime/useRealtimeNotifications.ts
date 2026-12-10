import { useEffect } from 'react';
import { Client } from '@stomp/stompjs';
import { useQueryClient } from '@tanstack/react-query';
import { listNotifications } from '../api/notifications';
import { useSession } from '../auth/session';
import { playNotificationSound } from './sound';
import { useToasts, type LifecycleType, type ModerationType } from './toastStore';

/** Message poussé par notification-service sur /user/queue/notifications. */
export interface NotificationPush {
  id: string;
  type: string;
  donationId: string;
  /** Vide pour un don antérieur au service de notification. */
  donationTitle: string | null;
  message?: string;
  distanceM: number | null;
  weightKg?: number | null;
  points?: number | null;
  /** Fin du blocage pour association.blocked. */
  expireAt?: string | null;
  donationCreatedAt?: string;
}

/** Événements de cycle de vie : un changement de statut d'un don, pour son donateur ou son association. */
const LIFECYCLE: Record<string, LifecycleType> = {
  'donation.reserved': 'reserved',
  'donation.released': 'released',
  'donation.collected': 'collected',
  'donation.expired': 'expired',
  'donation.cancelled': 'cancelled',
  // Seule la réservation est annulée (le don redevient disponible) : autre texte que « don annulé ».
  'reservation.cancelled': 'reservationCancelled',
};

/** Modération (US-28) : un type par action, pour que l'écran choisisse son texte. */
const MODERATION: Record<string, ModerationType> = {
  'donation.hidden': 'hidden',
  'donation.restored': 'restored',
  'donation.deleted': 'deleted',
  'report.accepted': 'reportAccepted',
  'report.rejected': 'reportRejected',
};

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

/** Écrans à relire quand un don change de statut : cartes, détail, « Mes dons », « Ma réservation », notifications et tableau de bord (les chiffres bougent après une collecte). */
const REFRESHED_QUERIES = [
  'donations',
  'donation',
  'my-donations',
  'my-reservations',
  'reservation',
  'notifications',
  'my-stats',
  'leaderboard', // classement du mois : les points bougent à chaque collecte
  'profile', // bannière de blocage sur la carte
];

/**
 * Temps réel pour un utilisateur connecté (US-21, US-22) : connexion STOMP sur /ws avec le JWT.
 * - Association et donateur : alerte à chaque notification personnelle (/user/queue/notifications) : nouveau don
 *   proche (ou don dont le rayon vient de s'élargir à 10 km, même alerte), réservé, libéré, collecté, expiré, annulé. Les écrans concernés sont relus à chaque message.
 * - Association : mise à jour des cartes (/topic/donations) et rattrapage des dons arrivés pendant qu'elle était
 *   hors ligne (GET /api/notifications).
 * La reconnexion automatique reprend avec le jeton de session courant.
 */
export function useRealtimeNotifications() {
  const queryClient = useQueryClient();
  const loggedIn = useSession((s) => s.accessToken !== null);
  const role = useSession((s) => s.role);
  const addToast = useToasts((s) => s.add);

  useEffect(() => {
    if (!loggedIn || (role !== 'ASSOCIATION' && role !== 'DONOR')) {
      return;
    }
    const isAssociation = role === 'ASSOCIATION';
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
          const lifecycle = LIFECYCLE[push.type];
          const moderation = MODERATION[push.type];
          if (push.type === 'association.blocked') {
            addToast({
              id: push.id,
              kind: 'blocked',
              until: push.expireAt ?? null,
              message: push.message ?? '',
            });
          } else if (
            push.type === 'reservation.disputed' ||
            push.type === 'reservation.dispute_resolved'
          ) {
            addToast({
              id: push.id,
              kind: 'dispute',
              event: push.type === 'reservation.disputed' ? 'disputed' : 'resolved',
              audience: isAssociation ? 'association' : 'donor',
            });
          } else if (push.type.startsWith('badge.')) {
            // badge.hero, badge.legend, badge.ambassador : le code du badge est la fin du type
            addToast({
              id: push.id,
              kind: 'badge',
              code: push.type.slice('badge.'.length).toUpperCase(),
              message: push.message ?? '',
            });
          } else if (moderation) {
            addToast({
              id: push.id,
              kind: 'moderation',
              event: moderation,
              audience: isAssociation ? 'association' : 'donor',
              title: push.donationTitle ?? null,
              message: push.message ?? '',
            });
          } else if (lifecycle) {
            addToast({
              id: push.id,
              kind: 'lifecycle',
              event: lifecycle,
              audience: isAssociation ? 'association' : 'donor',
              donationId: push.donationId,
              title: push.donationTitle ?? null,
              message: push.message ?? '',
              weightKg: push.weightKg ?? null,
              points: push.points ?? null,
            });
          } else {
            if (import.meta.env.DEV && push.donationCreatedAt) {
              const delay = Date.now() - Date.parse(push.donationCreatedAt);
              console.info(`[realtime] nouveau don reçu ${delay} ms après sa publication`);
            }
            addToast({
              id: push.id,
              kind: 'donation',
              donationId: push.donationId,
              title: push.donationTitle ?? '',
              distanceM: push.distanceM ?? null,
            });
            writeLastSeen(key, Date.now()); // seuls les nouveaux dons comptent comme « déjà vus »
          }
          playNotificationSound();
          for (const name of REFRESHED_QUERIES) {
            void queryClient.invalidateQueries({ queryKey: [name] });
          }
        });
        if (isAssociation) {
          client.subscribe('/topic/donations', () => {
            void queryClient.invalidateQueries({ queryKey: ['donations'] });
            void queryClient.invalidateQueries({ queryKey: ['donation'] });
          });
          void catchUp(key);
        }
      },
    });

    async function catchUp(storageKey: string) {
      const lastSeen = readLastSeen(storageKey);
      const connectedAt = Date.now();
      try {
        const page = await listNotifications(0, 20);
        const missed = (page.content ?? []).filter(
          (n) =>
            // « donation.widened » : le rayon du don vient de s'élargir jusqu'à cette association (US-24)
            (n.type === 'donation.created' || n.type === 'donation.widened') &&
            !n.read &&
            Date.parse(n.createdAt ?? '') > lastSeen,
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
