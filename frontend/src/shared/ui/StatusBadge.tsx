import clsx from 'clsx';
import type { ReactNode } from 'react';

type Tone = 'success' | 'warning' | 'done' | 'neutral' | 'danger';

const TONES: Record<Tone, string> = {
  success: 'bg-green-100 text-green-900',
  warning: 'bg-amber-100 text-amber-900',
  done: 'bg-ink text-white',
  neutral: 'bg-gray-100 text-gray-800',
  danger: 'bg-red-100 text-red-900',
};

/** Ton d'un statut de don ou de réservation (le texte du statut est toujours écrit : la couleur n'est qu'un repère). */
export function toneOf(status?: string): Tone {
  switch (status) {
    case 'AVAILABLE':
      return 'success';
    case 'RESERVED':
    case 'ACTIVE':
      return 'warning';
    case 'COLLECTED':
      return 'done';
    case 'DISPUTED':
    case 'BLOCKED':
    case 'REMOVED':
      return 'danger';
    default:
      return 'neutral';
  }
}

export function StatusBadge({ status, children }: { status?: string; children: ReactNode }) {
  return (
    <span
      className={clsx(
        'shrink-0 rounded-full px-3 py-1 text-sm font-semibold',
        TONES[toneOf(status)],
      )}
    >
      {children}
    </span>
  );
}
