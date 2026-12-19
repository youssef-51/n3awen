import { useEffect, useState } from 'react';
import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Link } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import {
  collectReservation,
  collectReservationByQr,
  listMyDonations,
  type CollectResult,
  type MyDonation,
} from '../../shared/api/myDonations';
import { apiErrorCode, apiErrorDetails } from '../../shared/api/errors';
import { Button } from '../../shared/ui/Button';
import { Field } from '../../shared/ui/Field';
import { serverNow } from '../../shared/time/serverClock';
import { CancelReservationButton } from '../reservations/CancelReservationButton';
import { Countdown, formatRemaining } from '../reservations/Countdown';
import { useNow } from '../reservations/useNow';
import { Pager } from '../../shared/ui/Pager';
import { DisputeAnswer } from './DisputeAnswer';
import { DonationActions } from './DonationActions';
import { QrScanner } from './QrScanner';
import { StatusBadge } from '../../shared/ui/StatusBadge';
import { EmptyState } from '../../shared/ui/EmptyState';
import { StepPublish } from '../home/illustrations';

type CollectError =
  | { kind: 'invalid'; attemptsLeft: number | null; source: 'code' | 'qr' }
  | { kind: 'wrongReservation' }
  | { kind: 'cameraUnavailable' }
  | { kind: 'locked' }
  | { kind: 'other'; code: string | null };

/**
 * Confirmation de la collecte : saisie du code à 6 chiffres dicté par l'association (US-18) ou scan de son QR code
 * (US-19). Les deux comptent sur le même compteur d'essais côté serveur.
 */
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

  const [scanning, setScanning] = useState(false);

  const collect = useMutation({
    mutationFn: (qrToken?: string) =>
      qrToken
        ? collectReservationByQr(donation.reservationId!, qrToken)
        : collectReservation(donation.reservationId!, code),
    onSuccess: onCollected,
    onError: (e) => {
      const errorCode = apiErrorCode(e);
      const details = apiErrorDetails(e);
      const until = typeof details.lockedUntil === 'string' ? Date.parse(details.lockedUntil) : NaN;
      if (!Number.isNaN(until)) setLockedUntil(until);
      setCode('');
      if (errorCode === 'INVALID_PICKUP_CODE' || errorCode === 'INVALID_QR_TOKEN') {
        setError({
          kind: 'invalid',
          attemptsLeft: typeof details.attemptsLeft === 'number' ? details.attemptsLeft : null,
          source: errorCode === 'INVALID_QR_TOKEN' ? 'qr' : 'code',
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

  const onScan = (text: string) => {
    setScanning(false);
    // Le jeton commence par l'identifiant de la réservation : un QR d'une autre réservation est écarté ici, sans
    // consommer un des 5 essais (le donateur qui a plusieurs dons peut se tromper de QR).
    if (text.split('.')[0] !== donation.reservationId) {
      setError({ kind: 'wrongReservation' });
      return;
    }
    collect.mutate(text);
  };

  let message: string | null = null;
  if (locked) {
    message = t('myDonations.locked', { time: formatRemaining(lockedMs) });
  } else if (error?.kind === 'wrongReservation') {
    message = t('myDonations.scanWrongReservation');
  } else if (error?.kind === 'cameraUnavailable') {
    message = t('myDonations.scanCameraDenied');
  } else if (error?.kind === 'invalid') {
    const prefix = error.source === 'qr' ? 'invalidQr' : 'invalidCode';
    message =
      error.attemptsLeft === null
        ? t(`myDonations.${prefix}`)
        : t(`myDonations.${prefix}Left`, { count: error.attemptsLeft });
  } else if (error?.kind === 'other') {
    message = t(`apiErrors.${error.code ?? 'UNKNOWN'}`, { defaultValue: t('apiErrors.UNKNOWN') });
  }

  return (
    <form
      className="mt-3 space-y-3 rounded-lg bg-gray-50 p-3"
      onSubmit={(e) => {
        e.preventDefault();
        if (canSubmit) collect.mutate(undefined);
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
      {scanning ? (
        <div className="space-y-2">
          <p className="text-sm text-gray-600">{t('myDonations.scanQrHelp')}</p>
          <QrScanner
            onScan={onScan}
            onUnavailable={() => {
              setScanning(false);
              setError({ kind: 'cameraUnavailable' });
            }}
          />
          <Button type="button" variant="outline" onClick={() => setScanning(false)}>
            {t('myDonations.scanClose')}
          </Button>
        </div>
      ) : (
        <Button
          type="button"
          variant="outline"
          disabled={collect.isPending || locked}
          onClick={() => {
            setError(null);
            setScanning(true);
          }}
        >
          {t('myDonations.scanQr')}
        </Button>
      )}
    </form>
  );
}

const PAGE_SIZE = 20;

/**
 * « Mes dons » du donateur (US-14) : l'historique paginé de ses dons avec statut et date, et pour ceux qui sont
 * réservés le compte à rebours et la confirmation de la collecte (code ou QR, US-18 et US-19).
 */
export default function MyDonationsPage() {
  const { t, i18n } = useTranslation();
  const queryClient = useQueryClient();
  const now = useNow();
  const [page, setPage] = useState(0);
  const [collected, setCollected] = useState<CollectResult | null>(null);
  const [notice, setNotice] = useState<string | null>(null);

  const waitingForRelease = (donations: MyDonation[] | undefined, at: number) =>
    donations?.some(
      (d) =>
        d.status === 'RESERVED' &&
        d.reservationExpiresAt &&
        Date.parse(d.reservationExpiresAt) <= at,
    ) ?? false;

  const { data, error, isLoading, isFetching, refetch } = useQuery({
    queryKey: ['my-donations', page],
    queryFn: () => listMyDonations(page, PAGE_SIZE),
    placeholderData: keepPreviousData,
    // Délai écoulé mais pas encore libérée par le serveur : on relit toutes les 5 s jusqu'au changement de statut.
    refetchInterval: (query) =>
      waitingForRelease(query.state.data?.content, serverNow()) ? 5000 : false,
  });

  // Délai écoulé : on relit tout de suite l'état, puis refetchInterval prend le relais jusqu'à la libération.
  const elapsed = waitingForRelease(data?.content, now);
  useEffect(() => {
    if (elapsed) void refetch();
  }, [elapsed, refetch]);

  return (
    <section className="mx-auto max-w-md space-y-4 p-4">
      <h1 className="text-2xl font-bold">{t('myDonations.title')}</h1>

      {notice && (
        <p role="status" className="rounded-lg bg-green-50 p-3 font-semibold text-green-800">
          {notice}
        </p>
      )}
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
        <EmptyState
          Art={StepPublish}
          message={t('myDonations.empty')}
          action={
            <Link
              to="/donations/new"
              className="inline-flex min-h-11 items-center rounded-full bg-brand px-5 py-2 font-semibold text-white hover:bg-brand-dark"
            >
              {t('donation.postTitle')}
            </Link>
          }
        />
      )}

      <ul className="space-y-3">
        {data?.content?.map((donation) => {
          const reservationOpen =
            donation.status === 'RESERVED' &&
            donation.reservationId &&
            donation.reservationExpiresAt &&
            Date.parse(donation.reservationExpiresAt) > now;
          return (
            <li
              key={donation.id}
              className="rounded-2xl border border-gray-200 bg-white p-4 shadow-sm"
            >
              <div className="flex items-start justify-between gap-2">
                <h2 className="text-lg font-semibold">{donation.title}</h2>
                <StatusBadge status={donation.status}>
                  {t(`detail.status.${donation.status}`)}
                </StatusBadge>
              </div>
              <p className="text-sm text-gray-500">
                {t('myDonationsExtra.createdAt', {
                  date: new Intl.DateTimeFormat(i18n.language, {
                    dateStyle: 'medium',
                    timeStyle: 'short',
                  }).format(new Date(donation.createdAt!)),
                })}
              </p>
              {reservationOpen ? (
                <>
                  <div className="mt-3">
                    <Countdown expiresAt={donation.reservationExpiresAt!} />
                  </div>
                  <CollectForm
                    donation={donation}
                    onCollected={(result) => {
                      setNotice(null);
                      setCollected(result);
                      void queryClient.invalidateQueries({ queryKey: ['my-donations'] });
                      void queryClient.invalidateQueries({ queryKey: ['my-stats'] });
                    }}
                  />
                  <CancelReservationButton
                    reservationId={donation.reservationId!}
                    audience="donor"
                    onCancelled={() => {
                      setCollected(null);
                      setNotice(t('myDonations.reservationCancelledNotice'));
                      void queryClient.invalidateQueries({ queryKey: ['my-donations'] });
                    }}
                    onFailed={() => void refetch()}
                  />
                </>
              ) : donation.status === 'RESERVED' ? (
                <p className="mt-2 text-sm text-gray-600">{t('myDonations.reservationEnded')}</p>
              ) : (
                donation.status === 'AVAILABLE' && (
                  <DonationActions
                    donation={donation}
                    onNotice={(message) => {
                      setCollected(null);
                      setNotice(message);
                    }}
                    onDone={() =>
                      void queryClient.invalidateQueries({ queryKey: ['my-donations'] })
                    }
                  />
                )
              )}
              {donation.disputeReservationId && (
                <DisputeAnswer
                  donation={donation}
                  onAnswered={(confirmed) => {
                    setCollected(null);
                    setNotice(
                      t(confirmed ? 'donorDispute.acceptedNotice' : 'donorDispute.rejectedNotice'),
                    );
                    void queryClient.invalidateQueries({ queryKey: ['my-donations'] });
                    void queryClient.invalidateQueries({ queryKey: ['my-stats'] });
                  }}
                  onFailed={() => void refetch()}
                />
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

      <Link to="/donations/new" className="block text-center text-brand underline">
        {t('myDonations.post')}
      </Link>
    </section>
  );
}
