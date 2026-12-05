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

  const text =
    toast.kind === 'missed'
      ? t('notifications.missed', { count: toast.count })
      : toast.distanceM === null
        ? t('notifications.newDonationNoDistance', { title: toast.title })
        : t('notifications.newDonation', {
            distance: formatDistance(toast.distanceM, i18n.language, t),
            title: toast.title,
          });
  const href = toast.kind === 'missed' ? '/donations' : `/donations/${toast.donationId}`;

  return (
    <li className="flex items-start gap-3 rounded-lg border border-brand bg-white p-3 shadow-lg">
      <div className="flex-1 space-y-1">
        <p className="text-base font-semibold">{text}</p>
        <Link to={href} onClick={() => dismiss(toast.id)} className="text-brand underline">
          {toast.kind === 'missed' ? t('notifications.viewMap') : t('notifications.view')}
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
