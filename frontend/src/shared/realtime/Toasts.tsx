import { useEffect } from 'react';
import { Link } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import { formatDistance } from './formatDistance';
import { useToasts, type Toast } from './toastStore';

const AUTO_DISMISS_MS = 12_000;

function ToastItem({ toast }: { toast: Toast }) {
  const { t, i18n } = useTranslation();
  const dismiss = useToasts((s) => s.dismiss);

  useEffect(() => {
    const timer = setTimeout(() => dismiss(toast.id), AUTO_DISMISS_MS);
    return () => clearTimeout(timer);
  }, [toast.id, dismiss]);

  let text: string;
  let href: string;
  let linkLabel: string;
  if (toast.kind === 'missed') {
    text = t('notifications.missed', { count: toast.count });
    href = '/donations';
    linkLabel = t('notifications.viewMap');
  } else if (toast.kind === 'blocked') {
    // Date de fin absente (ne devrait pas arriver) : le texte français du serveur reste lisible.
    text =
      toast.until === null
        ? toast.message
        : t('notifications.blocked', { date: new Date(toast.until).toLocaleString(i18n.language) });
    href = '/donations';
    linkLabel = t('notifications.viewMap');
  } else if (toast.kind === 'dispute') {
    text = t(`notifications.dispute.${toast.event}`);
    href = toast.audience === 'donor' ? '/me/donations' : '/me/reservations';
    linkLabel =
      toast.audience === 'donor'
        ? t('notifications.viewMyDonations')
        : t('notifications.viewMyCollections');
  } else if (toast.kind === 'badge') {
    // Nom traduit du badge ; un code inconnu garde le texte français du serveur.
    const known = i18n.exists(`dashboard.badge.${toast.code}`);
    text = known
      ? t('notifications.badgeEarned', { badge: t(`dashboard.badge.${toast.code}`) })
      : toast.message;
    href = '/profile';
    linkLabel = t('notifications.viewProfile');
  } else if (toast.kind === 'moderation') {
    // Titre inconnu : le texte français du serveur reste lisible.
    text =
      toast.title === null
        ? toast.message
        : t(`notifications.moderation.${toast.event}`, {
            title: toast.title,
            defaultValue: toast.message,
          });
    // Un don de donateur : « Mes dons » ; un signalement d'association : la carte des dons.
    const toDonations = toast.audience === 'donor';
    href = toDonations ? '/me/donations' : '/donations';
    linkLabel = toDonations ? t('notifications.viewMyDonations') : t('notifications.viewMap');
  } else if (toast.kind === 'lifecycle') {
    const locale = i18n.language === 'ar' ? 'ar-MA' : 'fr-FR';
    const weight =
      toast.weightKg === null ? '' : new Intl.NumberFormat(locale).format(toast.weightKg);
    // Don antérieur au service (titre inconnu) : le texte français du serveur reste lisible.
    text =
      toast.title === null
        ? toast.message
        : t(`notifications.lifecycle.${toast.event}.${toast.audience}`, {
            title: toast.title,
            weight,
            defaultValue: toast.message,
          });
    if (toast.points !== null && toast.points > 0) {
      text += ` ${t('notifications.lifecycle.points', { count: toast.points })}`;
    }
    href = toast.audience === 'donor' ? '/me/donations' : '/donations';
    linkLabel =
      toast.audience === 'donor' ? t('notifications.viewMyDonations') : t('notifications.viewMap');
  } else {
    text =
      toast.distanceM === null
        ? t('notifications.newDonationNoDistance', { title: toast.title })
        : t('notifications.newDonation', {
            distance: formatDistance(toast.distanceM, i18n.language, t),
            title: toast.title,
          });
    href = `/donations/${toast.donationId}`;
    linkLabel = t('notifications.view');
  }

  return (
    <li className="flex items-start gap-3 rounded-lg border border-brand bg-white p-3 shadow-lg">
      <div className="flex-1 space-y-1">
        <p className="text-base font-semibold">{text}</p>
        <Link to={href} onClick={() => dismiss(toast.id)} className="text-brand underline">
          {linkLabel}
        </Link>
      </div>
      <button
        type="button"
        onClick={() => dismiss(toast.id)}
        aria-label={t('notifications.dismiss')}
        className="min-h-12 min-w-12 text-xl text-gray-600"
      >
        ×
      </button>
    </li>
  );
}

/** Alertes en direct en bas de l'écran (zone annoncée par les lecteurs d'écran). */
export default function Toasts() {
  const { t } = useTranslation();
  const toasts = useToasts((s) => s.toasts);

  return (
    <ul
      aria-live="polite"
      aria-label={t('notifications.region')}
      className="pointer-events-none fixed inset-x-0 bottom-4 z-[1000] mx-auto flex max-w-md flex-col gap-2 px-3 [&>li]:pointer-events-auto"
    >
      {toasts.map((toast) => (
        <ToastItem key={toast.id} toast={toast} />
      ))}
    </ul>
  );
}
