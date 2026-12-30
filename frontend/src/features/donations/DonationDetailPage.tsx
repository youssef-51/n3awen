import { isAxiosError } from 'axios';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useRef } from 'react';
import { Link, useNavigate, useParams } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import { getDonation } from '../../shared/api/donations';
import { apiErrorCode, apiErrorDetails } from '../../shared/api/errors';
import { reserveDonation } from '../../shared/api/reservations';
import { getMyStats } from '../../shared/api/stats';
import { useSession } from '../../shared/auth/session';
import { NoShowWarning } from '../../shared/ui/NoShowWarning';
import { Button } from '../../shared/ui/Button';
import { ReportDonation } from './ReportDonation';
import { useTimeLeft } from './useTimeLeft';

/** « Détail du don » (US-11) : tout ce qu'il faut savoir avant de réserver. */
export default function DonationDetailPage() {
  const { t, i18n } = useTranslation();
  const timeLeft = useTimeLeft();
  const { id = '' } = useParams();
  const navigate = useNavigate();
  const queryClient = useQueryClient();
  // Une clé par ouverture de la page : un double clic ou un nouvel essai ne réserve jamais deux fois.
  const idempotencyKey = useRef(crypto.randomUUID());

  const { data: donation, error } = useQuery({
    queryKey: ['donation', id],
    queryFn: () => getDonation(id),
    retry: false,
  });

  // Compteur de non-collectes : à seuil − 1, on avertit avant chaque réservation (N3W-27)
  const role = useSession((s) => s.role);
  const { data: stats } = useQuery({
    queryKey: ['my-stats'],
    queryFn: getMyStats,
    enabled: role === 'ASSOCIATION',
    retry: false,
  });

  const reserve = useMutation({
    mutationFn: () => reserveDonation(id, idempotencyKey.current),
    onSuccess: (reservation) => {
      void queryClient.invalidateQueries({ queryKey: ['donation', id] });
      navigate(`/reservations/${reservation.id}`, {
        state: { pickupCode: reservation.pickupCode },
      });
    },
    onError: () => void queryClient.invalidateQueries({ queryKey: ['donation', id] }),
  });

  if (isAxiosError(error) && error.response?.status === 403) {
    return (
      <section className="mx-auto max-w-md space-y-4 p-6 text-center">
        <p role="alert" className="text-base">
          {t('map.notVerified')}
        </p>
        <Link to="/association/verification" className="block text-brand underline">
          {t('map.goVerification')}
        </Link>
      </section>
    );
  }
  if (error) {
    return (
      <section className="mx-auto max-w-md space-y-4 p-6 text-center">
        <p role="alert" className="text-base">
          {t('detail.notFound')}
        </p>
        <Link to="/donations" className="block text-brand underline">
          {t('detail.back')}
        </Link>
      </section>
    );
  }
  if (!donation) {
    return <p className="p-6 text-center text-gray-600">{t('detail.loading')}</p>;
  }

  const available = donation.status === 'AVAILABLE';

  function reserveErrorMessage() {
    const code = apiErrorCode(reserve.error);
    const blockedUntil = apiErrorDetails(reserve.error).blockedUntil;
    const date =
      typeof blockedUntil === 'string' ? new Date(blockedUntil).toLocaleString(i18n.language) : '';
    return t(`apiErrors.${code ?? 'UNKNOWN'}`, { defaultValue: t('apiErrors.UNKNOWN'), date });
  }
  const allergens = donation.allergens ?? [];

  return (
    <article className="mx-auto max-w-md space-y-4 p-4">
      <Link to="/donations" className="text-brand underline">
        {t('detail.back')}
      </Link>

      {donation.photoUrl ? (
        <img
          src={donation.photoUrl}
          alt={donation.title}
          className="h-48 w-full rounded-lg object-cover"
        />
      ) : (
        <div className="flex h-48 items-center justify-center rounded-lg bg-gray-100 text-gray-500">
          {t('detail.photoMissing')}
        </div>
      )}

      <div className="flex items-start justify-between gap-3">
        <h1 className="text-2xl font-bold">{donation.title}</h1>
        <span className="rounded bg-gray-100 px-2 py-1 text-sm font-semibold">
          {t(`detail.status.${donation.status}`)}
        </span>
      </div>
      {donation.description && <p className="text-base">{donation.description}</p>}

      <dl className="grid grid-cols-2 gap-3 text-base">
        <Info
          label={t('detail.quantity')}
          value={`${donation.quantity} · ${t(`map.types.${donation.type}`)}`}
        />
        <Info label={t('detail.weight')} value={`${donation.weightKg} kg`} />
        <Info label={t('detail.distance')} value={t('map.away', { km: donation.distanceKm })} />
        <Info
          label={t('detail.timeLeft')}
          value={available ? timeLeft(donation.expireAt!) : t('map.expired')}
        />
        <Info label={t('detail.donor')} value={donation.donorName ?? ''} />
        {donation.storage && (
          <Info label={t('detail.storage')} value={t(`detail.storages.${donation.storage}`)} />
        )}
      </dl>

      <div>
        <h2 className="text-base font-semibold">{t('detail.allergens')}</h2>
        {allergens.length > 0 ? (
          <ul className="mt-1 flex flex-wrap gap-2">
            {allergens.map((a) => (
              <li key={a} className="rounded bg-urgent px-2 py-1 text-sm font-semibold text-black">
                {t(`allergens.${a}`, { defaultValue: a })}
              </li>
            ))}
          </ul>
        ) : (
          <p className="text-sm text-gray-600">{t('detail.noAllergens')}</p>
        )}
      </div>

      {donation.reservedByMe ? (
        <div className="space-y-1 rounded-lg border border-brand p-3">
          <p className="font-semibold">{t('detail.reservedByYou')}</p>
          {donation.donorPhone && (
            <p>
              {t('detail.phone')} :{' '}
              <a href={`tel:${donation.donorPhone}`} dir="ltr" className="text-brand underline">
                {donation.donorPhone}
              </a>
            </p>
          )}
        </div>
      ) : (
        <p className="text-sm text-gray-600">{t('detail.phoneHidden')}</p>
      )}

      {available ? (
        <div className="space-y-2">
          <NoShowWarning count={stats?.noShowCount} limit={stats?.noShowLimit} />
          <Button onClick={() => reserve.mutate()} disabled={reserve.isPending}>
            {reserve.isPending ? t('detail.reserving') : t('detail.reserve')}
          </Button>
          {reserve.isError && (
            <p role="alert" className="mt-2 text-base text-red-700">
              {reserveErrorMessage()}
            </p>
          )}
        </div>
      ) : (
        !donation.reservedByMe && <p className="text-base">{t('detail.unavailable')}</p>
      )}

      {(role === 'ASSOCIATION' || role === 'DONOR') && (
        <ReportDonation donationId={id} role={role} />
      )}
    </article>
  );
}

function Info({ label, value }: { label: string; value: string }) {
  return (
    <div>
      <dt className="text-sm text-gray-600">{label}</dt>
      <dd className="font-semibold">{value}</dd>
    </div>
  );
}
