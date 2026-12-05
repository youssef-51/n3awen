import { useQuery } from '@tanstack/react-query';
import { Link, useLocation, useParams } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import { getDonation } from '../../shared/api/donations';
import { getReservation } from '../../shared/api/reservations';
import { useNow } from './useNow';

/** Minutes et secondes restantes, ex. « 14:05 ». */
function formatRemaining(ms: number) {
  const totalSeconds = Math.max(0, Math.floor(ms / 1000));
  const minutes = Math.floor(totalSeconds / 60);
  const seconds = totalSeconds % 60;
  return `${minutes}:${String(seconds).padStart(2, '0')}`;
}

/**
 * « Ma réservation » (US-15) : compte à rebours, code de collecte et coordonnées du donateur.
 * Le code n'est donné par le serveur qu'à la création : il arrive ici par l'état de navigation, jamais par l'URL.
 */
export default function ReservationPage() {
  const { t } = useTranslation();
  const { id = '' } = useParams();
  const location = useLocation();
  const pickupCode = (location.state as { pickupCode?: string | null } | null)?.pickupCode ?? null;
  const now = useNow();

  const { data: reservation, error } = useQuery({
    queryKey: ['reservation', id],
    queryFn: () => getReservation(id),
    retry: false,
  });
  const donationId = reservation?.donationId;
  const { data: donation } = useQuery({
    queryKey: ['donation', donationId],
    queryFn: () => getDonation(donationId!),
    enabled: Boolean(donationId),
    retry: false,
  });

  if (error) {
    return (
      <section className="mx-auto max-w-md space-y-4 p-6 text-center">
        <p role="alert" className="text-base">
          {t('reservation.notFound')}
        </p>
        <Link to="/donations" className="block text-brand underline">
          {t('reservation.back')}
        </Link>
      </section>
    );
  }
  if (!reservation) {
    return <p className="p-6 text-center text-gray-600">{t('reservation.loading')}</p>;
  }

  const remainingMs = new Date(reservation.expiresAt!).getTime() - now;
  const active = reservation.status === 'ACTIVE';

  return (
    <article className="mx-auto max-w-md space-y-4 p-4">
      <h1 className="text-2xl font-bold">{t('reservation.title')}</h1>
      {donation && <p className="text-lg font-semibold">{donation.title}</p>}

      {active && remainingMs > 0 ? (
        <div className="rounded-lg bg-gray-100 p-4 text-center">
          <p className="text-sm text-gray-600">{t('reservation.timeLeft')}</p>
          <p className="text-4xl font-bold tabular-nums" aria-live="off">
            {formatRemaining(remainingMs)}
          </p>
        </div>
      ) : (
        <p role="status" className="rounded-lg bg-gray-100 p-4 text-center font-semibold">
          {active ? t('reservation.expired') : t(`reservation.status.${reservation.status}`)}
        </p>
      )}

      {active &&
        remainingMs > 0 &&
        (pickupCode ? (
          <div className="space-y-1 rounded-lg border-2 border-brand p-4 text-center">
            <p className="text-sm text-gray-600">{t('reservation.code')}</p>
            <p className="text-4xl font-bold tracking-widest">{pickupCode}</p>
            <p className="text-sm text-gray-600">{t('reservation.codeHelp')}</p>
          </div>
        ) : (
          <p className="text-sm text-gray-600">{t('reservation.noCode')}</p>
        ))}

      {donation && (
        <dl className="space-y-2 text-base">
          <div>
            <dt className="text-sm text-gray-600">{t('reservation.donor')}</dt>
            <dd className="font-semibold">{donation.donorName}</dd>
          </div>
          {donation.donorPhone && (
            <div>
              <dt className="text-sm text-gray-600">{t('reservation.phone')}</dt>
              <dd>
                <a
                  href={`tel:${donation.donorPhone}`}
                  className="font-semibold text-brand underline"
                >
                  {donation.donorPhone}
                </a>
              </dd>
            </div>
          )}
        </dl>
      )}

      <Link to="/donations" className="block text-center text-brand underline">
        {t('reservation.back')}
      </Link>
    </article>
  );
}
