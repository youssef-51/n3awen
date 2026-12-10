import { create } from 'zustand';

/** Changement de statut d'un don : le texte dépend du type d'événement et de qui le lit (donateur ou association). */
export type LifecycleType =
  'reserved' | 'released' | 'collected' | 'expired' | 'cancelled' | 'reservationCancelled';

/** Modération (US-28) : un don masqué, rétabli ou supprimé, ou la décision prise sur un signalement. */
export type ModerationType =
  'hidden' | 'restored' | 'deleted' | 'reportAccepted' | 'reportRejected';

/**
 * Alerte en direct : un don proche, un résumé des dons arrivés pendant l'absence de l'association,
 * un changement de statut d'un don (réservé, libéré, collecté, expiré, annulé),
 * le blocage des réservations de l'association (until : fin du blocage),
 * une réclamation « j'étais sur place » déposée (pour le donateur) ou tranchée (N3W-51),
 * la modération d'un don signalé (don masqué, rétabli, supprimé ; signalement retenu ou non),
 * ou un badge débloqué (US-26).
 * title est vide pour un don antérieur au service : on affiche alors le texte français du serveur (message).
 */
export type Toast =
  | { id: string; kind: 'donation'; donationId: string; title: string; distanceM: number | null }
  | { id: string; kind: 'missed'; count: number }
  | { id: string; kind: 'blocked'; until: string | null; message: string }
  | {
      id: string;
      kind: 'dispute';
      event: 'disputed' | 'resolved';
      audience: 'donor' | 'association';
    }
  | {
      id: string;
      kind: 'badge';
      code: string;
      message: string;
    }
  | {
      id: string;
      kind: 'moderation';
      event: ModerationType;
      audience: 'donor' | 'association';
      title: string | null;
      message: string;
    }
  | {
      id: string;
      kind: 'lifecycle';
      event: LifecycleType;
      audience: 'donor' | 'association';
      donationId: string;
      title: string | null;
      message: string;
      weightKg: number | null;
      points: number | null;
    };

interface ToastState {
  toasts: Toast[];
  add: (toast: Toast) => void;
  dismiss: (id: string) => void;
  clear: () => void;
}

const MAX_VISIBLE = 3;

export const useToasts = create<ToastState>((set) => ({
  toasts: [],
  // Au plus 3 alertes à l'écran : un nouveau don chasse la plus ancienne.
  add: (toast) =>
    set((state) => ({
      toasts: [...state.toasts.filter((t) => t.id !== toast.id), toast].slice(-MAX_VISIBLE),
    })),
  dismiss: (id) => set((state) => ({ toasts: state.toasts.filter((t) => t.id !== id) })),
  clear: () => set({ toasts: [] }),
}));
