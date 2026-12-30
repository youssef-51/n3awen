import { useTranslation } from 'react-i18next';
import { useNow } from './useNow';

/** Temps restant au format m:ss : « 15:00 » en production, « 1:00 » avec le profil demo. */
export function formatRemaining(ms: number) {
  const totalSeconds = Math.max(0, Math.ceil(ms / 1000));
  return `${Math.floor(totalSeconds / 60)}:${String(totalSeconds % 60).padStart(2, '0')}`;
}

/**
 * Compte à rebours d'une réservation (US-16), le même chez le donateur et chez l'association.
 * Calculé depuis expiresAt avec l'heure du serveur. Orange : le temps presse.
 * Le composant disparaît à zéro : c'est à l'écran qui l'affiche de relire l'état (la libération est faite par
 * le serveur) et de montrer le nouveau statut.
 */
export function Countdown({ expiresAt }: { expiresAt: string }) {
  const { t } = useTranslation();
  const now = useNow();
  const remainingMs = Date.parse(expiresAt) - now;

  return (
    <div className="rounded-lg border border-orange-300 bg-orange-50 p-4 text-center">
      <p className="text-sm text-orange-800">{t('reservation.timeLeft')}</p>
      <p
        role="timer"
        aria-live="off"
        dir="ltr"
        className="text-4xl font-bold tabular-nums text-orange-700"
      >
        {formatRemaining(remainingMs)}
      </p>
    </div>
  );
}
