import { useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Link } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import {
  collectReservation,
  listMyDonations,
  type CollectResult,
  type MyDonation,
} from '../../shared/api/myDonations';
import { apiErrorCode, apiErrorDetails } from '../../shared/api/errors';
import { Button } from '../../shared/ui/Button';
import { Field } from '../../shared/ui/Field';
import { useNow } from '../reservations/useNow';

/** Minutes et secondes restantes, ex. « 4:05 ». */
function formatRemaining(ms: number) {
  const totalSeconds = Math.max(0, Math.ceil(ms / 1000));
  return `${Math.floor(totalSeconds / 60)}:${String(totalSeconds % 60).padStart(2, '0')}`;
}

type CollectError =
  | { kind: 'invalid'; attemptsLeft: number | null }
  | { kind: 'locked' }
  | { kind: 'other'; code: string | null };

/** Saisie du code à 6 chiffres dicté par l'association (US-18). */
function CollectForm({
  donation,
  onCollected,
}: {
  donation: MyDonation;
  onCollected: (result: CollectResult) => void;
}) {
  const { t } = useTranslation();
  const now = useNow();
  const [code, setCode] = useState('');
  const [error, setError] = useState<CollectError | null>(null);
  const [lockedUntil, setLockedUntil] = useState<number | null>(null);

  const collect = useMutation({
    mutationFn: () => collectReservation(donation.reservationId!, code),
    onSuccess: onCollected,
    onError: (e) => {
      const errorCode = apiErrorCode(e);
      const details = apiErrorDetails(e);
      const until = typeof details.lockedUntil === 'string' ? Date.parse(details.lockedUntil) : NaN;
      if (!Number.isNaN(until)) setLockedUntil(until);
      setCode('');
      if (errorCode === 'INVALID_PICKUP_CODE') {
        setError({
          kind: 'invalid',
          attemptsLeft: typeof details.attemptsLeft === 'number' ? details.attemptsLeft : null,
        });
      } else if (errorCode === 'PICKUP_CODE_LOCKED') {
        setError({ kind: 'locked' });
      } else {
        setError({ kind: 'other', code: errorCode });
      }
    },
  });

  const lockedMs = lockedUntil === null ? 0 : lockedUntil - now;
  const locked = lockedMs > 0;
  const canSubmit = /^\d{6}$/.test(code) && !collect.isPending && !locked;

  let message: string | null = null;
  if (locked) {
    message = t('myDonations.locked', { time: formatRemaining(lockedMs) });
  } else if (error?.kind === 'invalid') {
    message =
      error.attemptsLeft === null
        ? t('myDonations.invalidCode')
        : t('myDonations.invalidCodeLeft', { count: error.attemptsLeft });
  } else if (error?.kind === 'other') {
    message = t(`apiErrors.${error.code ?? 'UNKNOWN'}`, { defaultValue: t('apiErrors.UNKNOWN') });
  }

  return (
    <form
      className="mt-3 space-y-3 rounded-lg bg-gray-50 p-3"
      onSubmit={(e) => {
        e.preventDefault();
        if (canSubmit) collect.mutate();
      }}
    >
      <p className="text-sm text-gray-700">
        {t('myDonations.reservedBy', { name: donation.associationName })}
      </p>
      <Field
        label={t('myDonations.codeLabel')}
        name={`code-${donation.id}`}
        inputMode="numeric"
        autoComplete="off"
        maxLength={6}
        value={code}
        onChange={(e) => setCode(e.target.value.replace(/\D/g, ''))}
        error={message ?? undefined}
        disabled={locked}
      />
      <Button type="submit" disabled={!canSubmit}>
        {collect.isPending ? t('myDonations.confirming') : t('myDonations.confirm')}
      </Button>
    </form>
  );
}

/**
 * « Mes dons » du donateur (première version de US-14) : ses dons, et pour ceux qui sont réservés
 * le formulaire de saisie du code de collecte (US-18).
 */
export default function MyDonationsPage() {
  const { t } = useTranslation();
  const queryClient = useQueryClient();
  const now = useNow();
  const [collected, setCollected] = useState<CollectResult | null>(null);

  const { data, error, isLoading } = useQuery({
    queryKey: ['my-donations'],
    queryFn: () => listMyDonations(),
  });

  return (
    <section className="mx-auto max-w-md space-y-4 p-4">
      <h1 className="text-2xl font-bold">{t('myDonations.title')}</h1>

      {collected && (
        <p role="status" className="rounded-lg bg-green-50 p-3 font-semibold text-green-800">
          {t('myDonations.collected', { weight: collected.weightKg })}
        </p>
      )}

      {isLoading && <p className="text-gray-600">{t('myDonations.loading')}</p>}
      {error && (
        <p role="alert" className="text-red-600">
          {t('apiErrors.UNKNOWN')}
        </p>
      )}
      {data && data.content?.length === 0 && (
        <p className="text-gray-600">{t('myDonations.empty')}</p>
      )}

      <ul className="space-y-3">
        {data?.content?.map((donation) => {
          const reservationOpen =
            donation.status === 'RESERVED' &&
            donation.reservationId &&
            donation.reservationExpiresAt &&
            Date.parse(donation.reservationExpiresAt) > now;
          return (
            <li key={donation.id} className="rounded-lg border p-3">
              <div className="flex items-start justify-between gap-2">
                <h2 className="text-lg font-semibold">{donation.title}</h2>
                <span className="shrink-0 rounded-full bg-gray-100 px-2 py-0.5 text-sm">
                  {t(`detail.status.${donation.status}`)}
                </span>
              </div>
              {reservationOpen ? (
                <CollectForm
                  donation={donation}
                  onCollected={(result) => {
                    setCollected(result);
                    void queryClient.invalidateQueries({ queryKey: ['my-donations'] });
                  }}
                />
              ) : (
                donation.status === 'RESERVED' && (
                  <p className="mt-2 text-sm text-gray-600">{t('myDonations.reservationEnded')}</p>
                )
              )}
            </li>
          );
        })}
      </ul>

      <Link to="/donations/new" className="block text-center text-brand underline">
        {t('myDonations.post')}
      </Link>
    </section>
  );
}
