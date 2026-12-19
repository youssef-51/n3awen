import { useState } from 'react';
import { keepPreviousData, useQuery, useQueryClient } from '@tanstack/react-query';
import { Link } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import { listMyReservations } from '../../shared/api/myReservations';
import { Pager } from '../../shared/ui/Pager';
import { DisputeButton } from './DisputeButton';
import { StatusBadge } from '../../shared/ui/StatusBadge';
import { EmptyState } from '../../shared/ui/EmptyState';
import { StepCollect } from '../home/illustrations';

const PAGE_SIZE = 20;

/**
 * « Mes collectes » de l'association (US-14) : l'historique de ses réservations, de la plus récente à la plus
 * ancienne, avec le statut et la date. Une réservation encore active renvoie vers « Ma réservation » (code, QR).
 * Une réservation libérée peut être contestée sous 24 h (« j'étais sur place », N3W-51).
 */
export default function MyReservationsPage() {
  const { t, i18n } = useTranslation();
  const queryClient = useQueryClient();
  const [page, setPage] = useState(0);
  const { data, error, isLoading, isFetching, refetch } = useQuery({
    queryKey: ['my-reservations', page],
    queryFn: () => listMyReservations(page, PAGE_SIZE),
    placeholderData: keepPreviousData,
  });
  const formatDate = new Intl.DateTimeFormat(i18n.language, {
    dateStyle: 'medium',
    timeStyle: 'short',
  });

  return (
    <section className="mx-auto max-w-2xl space-y-4 p-4">
      <h1 className="text-2xl font-bold">{t('myReservations.title')}</h1>

      {isLoading && <p className="text-gray-600">{t('myReservations.loading')}</p>}
      {error && (
        <div role="alert" className="space-y-2">
          <p className="text-red-600">{t('apiErrors.UNKNOWN')}</p>
          <button type="button" className="text-brand underline" onClick={() => void refetch()}>
            {t('myReservations.retry')}
          </button>
        </div>
      )}
      {data && data.content?.length === 0 && (
        <EmptyState Art={StepCollect} message={t('myReservations.empty')} />
      )}

      <ul className="space-y-3">
        {data?.content?.map((r) => {
          const active = r.status === 'ACTIVE' && Date.parse(r.expiresAt!) > Date.now();
          return (
            <li key={r.id} className="rounded-2xl border border-gray-200 bg-white p-4 shadow-sm">
              <div className="flex items-start justify-between gap-2">
                <h2 className="text-lg font-semibold">{r.donationTitle}</h2>
                <StatusBadge status={r.status}>{t(`reservation.status.${r.status}`)}</StatusBadge>
              </div>
              <p className="text-sm text-gray-700">
                {t('myReservations.donor', { name: r.donorName })} ·{' '}
                {t('myReservations.weight', { weight: r.weightKg })}
              </p>
              <p className="text-sm text-gray-500">
                {r.status === 'COLLECTED' && r.collectedAt
                  ? t('myReservations.collectedAt', {
                      date: formatDate.format(new Date(r.collectedAt)),
                    })
                  : t('myReservations.reservedAt', {
                      date: formatDate.format(new Date(r.reservedAt!)),
                    })}
              </p>
              {r.disputeStatus && (
                <p className="mt-1 text-sm font-medium text-gray-700">
                  {t(`reservationDispute.status.${r.disputeStatus}`)}
                </p>
              )}
              {r.canDispute && (
                <DisputeButton
                  reservationId={r.id!}
                  onDone={() =>
                    void queryClient.invalidateQueries({ queryKey: ['my-reservations'] })
                  }
                />
              )}
              {active && (
                <Link
                  to={`/reservations/${r.id}`}
                  className="mt-2 inline-block text-sm font-medium text-brand underline"
                >
                  {t('myReservations.open')}
                </Link>
              )}
            </li>
          );
        })}
      </ul>

      <Pager
        page={page}
        totalPages={data?.totalPages ?? 0}
        onChange={setPage}
        disabled={isFetching}
      />
    </section>
  );
}
