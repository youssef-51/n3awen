import { create } from 'zustand';

/** Alerte en direct : un don proche, ou un résumé des dons arrivés pendant l'absence de l'association. */
export type Toast =
  | { id: string; kind: 'donation'; donationId: string; title: string; distanceM: number | null }
  | { id: string; kind: 'missed'; count: number };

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
