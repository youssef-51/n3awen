import { useTranslation } from 'react-i18next';

/**
 * Avertit l'association quand sa prochaine non-collecte déclencherait la pénalité (N3W-27, CDC 6.8) :
 * affiché dès que le compteur atteint seuil − 1 (2/3), sur le tableau de bord et avant chaque réservation.
 */
export function NoShowWarning({ count, limit }: { count?: number; limit?: number }) {
  const { t } = useTranslation();
  if (count === undefined || !limit || limit < 1 || count < limit - 1) return null;
  return (
    <p
      role="note"
      className="rounded-lg border border-orange-300 bg-orange-50 p-3 text-base text-orange-800"
    >
      {t('noShowWarning', { count, limit })}
    </p>
  );
}
