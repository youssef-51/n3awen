import { act, render, screen } from '@testing-library/react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import '../../shared/i18n/i18n';
import { resetServerClock, syncServerClock } from '../../shared/time/serverClock';
import { Countdown, formatRemaining } from './Countdown';

beforeEach(() => {
  vi.useFakeTimers();
  vi.setSystemTime(new Date('2026-12-05T10:00:00Z'));
});
afterEach(() => {
  resetServerClock();
  vi.useRealTimers();
});

describe('formatRemaining', () => {
  it('affiche 15:00 en production et 1:00 en mode demo', () => {
    expect(formatRemaining(15 * 60_000)).toBe('15:00');
    expect(formatRemaining(60_000)).toBe('1:00');
  });

  it('arrondit à la seconde supérieure et ne descend pas sous zéro', () => {
    expect(formatRemaining(899_200)).toBe('15:00');
    expect(formatRemaining(61_000)).toBe('1:01');
    expect(formatRemaining(-5000)).toBe('0:00');
  });
});

describe('Countdown', () => {
  it('affiche le temps restant en orange', () => {
    render(<Countdown expiresAt="2026-12-05T10:15:00Z" />);

    const timer = screen.getByRole('timer');
    expect(timer).toHaveTextContent('15:00');
    expect(timer).toHaveClass('text-orange-700');
  });

  it('décompte chaque seconde', () => {
    render(<Countdown expiresAt="2026-12-05T10:01:00Z" />);
    expect(screen.getByRole('timer')).toHaveTextContent('1:00');

    act(() => {
      vi.advanceTimersByTime(3000);
    });

    expect(screen.getByRole('timer')).toHaveTextContent('0:57');
  });

  it('suit l’heure du serveur quand le téléphone a une heure de retard', () => {
    // le serveur est une heure plus tard que le téléphone (10:00 + 1 h) : il reste 15 min pour lui, pas 1 h 15
    const sentAt = Date.now();
    syncServerClock(String(sentAt + 3_600_000), sentAt, sentAt);

    render(<Countdown expiresAt="2026-12-05T11:15:00Z" />);

    expect(screen.getByRole('timer')).toHaveTextContent('15:00');
  });

  it("se lit toujours de gauche à droite, même dans une page arabe (sinon 1:00 s'afficherait 00:1)", () => {
    render(<Countdown expiresAt="2026-12-05T10:01:00Z" />);
    expect(screen.getByRole('timer')).toHaveAttribute('dir', 'ltr');
  });
});
