import { useEffect, useState } from 'react';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { Link, useLocation, useParams } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import { getDonation } from '../../shared/api/donations';
import { getReservation } from '../../shared/api/reservations';
import { serverNow } from '../../shared/time/serverClock';
import { useNow } from './useNow';
import { Countdown } from './Countdown';
import { CancelReservationButton } from './CancelReservationButton';
import { ReservationQr } from './ReservationQr';

/**
 * « Ma réservation » (US-15) : compte à rebours, code de collecte et coordonnées du donateur.
 * Le code n'est donné par le serveur qu'à la création : il arrive ici par l'état de navigation, jamais par l'URL.
 */
export default function ReservationPage() {
  const { t } = useTranslation();
  const { id = '' } = useParams();
  const location = useLocation();
  const queryClient = useQueryClient();
  const pickupCode = (location.state as { pickupCode?: string | null } | null)?.pickupCode ?? null;
  const now = useNow();
  const [cancelled, setCancelled] = useState(false);

  const {
    data: reservation,
    error,
    refetch,
  } = useQuery({
    queryKey: ['reservation', id],
    queryFn: () => getReservation(id),
    retry: false,
    // Délai écoulé mais pas encore libérée par le serveur : on relit toutes les 5 s jusqu'au changement de statut.
    refetchInterval: (query) =>
      query.state.data?.status === 'ACTIVE' &&
      Date.parse(query.state.data.expiresAt!) <= serverNow()
        ? 5000
        : false,
  });
  const donationId = reservation?.donationId;
  const { data: donation } = useQuery({
    queryKey: ['donation', donationId],
    queryFn: () => getDonation(donationId!),
    enabled: Boolean(donationId),
    retry: false,
  });

  // Délai écoulé : on relit tout de suite l'état, puis refetchInterval prend le relais jusqu'à la libération.
  const elapsedWhileActive =
    reservation?.status === 'ACTIVE' && Date.parse(reservation.expiresAt!) <= now;
  useEffect(() => {
    if (elapsedWhileActive) void refetch();
  }, [elapsedWhileActive, refetch]);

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
        <Countdown expiresAt={reservation.expiresAt!} />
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
            <p dir="ltr" className="text-4xl font-bold tracking-widest">
              {pickupCode}
            </p>
            <p className="text-sm text-gray-600">{t('reservation.codeHelp')}</p>
          </div>
        ) : (
          <p className="text-sm text-gray-600">{t('reservation.noCode')}</p>
        ))}

      {active && remainingMs > 0 && <ReservationQr reservationId={reservation.id!} />}

      {cancelled && (
        <p role="status" className="rounded-lg bg-green-50 p-3 font-semibold text-green-800">
          {t('reservation.cancelledNotice')}
        </p>
      )}

      {active && remainingMs > 0 && (
        <CancelReservationButton
          reservationId={reservation.id!}
          audience="association"
          onCancelled={() => {
            setCancelled(true);
            void queryClient.invalidateQueries({ queryKey: ['reservation', id] });
            void queryClient.invalidateQueries({ queryKey: ['donation'] });
            void queryClient.invalidateQueries({ queryKey: ['donations'] });
          }}
          onFailed={() => void refetch()}
        />
      )}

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
                  dir="ltr"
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
