import { useState } from 'react';
import { useMutation } from '@tanstack/react-query';
import type { TFunction } from 'i18next';
import { useTranslation } from 'react-i18next';
import { apiErrorCode } from '../../shared/api/errors';
import { cancelReservation } from '../../shared/api/reservations';
import { Button } from '../../shared/ui/Button';

function errorMessage(error: unknown, t: TFunction) {
  const code = apiErrorCode(error);
  return (code && t(`apiErrors.${code}`, { defaultValue: '' })) || t('apiErrors.UNKNOWN');
}

/**
 * Annulation d'une réservation (US-20) en deux temps : le premier clic demande confirmation, car l'autre partie
 * est prévenue. L'association et le donateur voient la même action, avec un texte adapté à leur rôle.
 * onCancelled : la réservation est annulée ; onFailed : le serveur a refusé, l'écran doit relire l'état
 * (la réservation vient peut-être d'expirer ou d'être collectée).
 */
export function CancelReservationButton({
  reservationId,
  audience,
  onCancelled,
  onFailed,
}: {
  reservationId: string;
  audience: 'association' | 'donor';
  onCancelled: () => void;
  onFailed: () => void;
}) {
  const { t } = useTranslation();
  const [confirming, setConfirming] = useState(false);
  const [serverError, setServerError] = useState<string | null>(null);

  const cancel = useMutation({
    mutationFn: () => cancelReservation(reservationId),
    onSuccess: onCancelled,
    onError: (e) => {
      setServerError(errorMessage(e, t));
      setConfirming(false);
      onFailed();
    },
  });

  if (confirming) {
    return (
      <div className="mt-3 space-y-3 rounded-lg bg-red-50 p-3">
        <p className="text-base text-red-800">{t(`reservation.cancelConfirm.${audience}`)}</p>
        <div className="flex gap-2">
          <Button type="button" disabled={cancel.isPending} onClick={() => cancel.mutate()}>
            {cancel.isPending ? t('reservation.cancelling') : t('reservation.cancelYes')}
          </Button>
          <button
            type="button"
            className="px-3 text-gray-700 underline"
            disabled={cancel.isPending}
            onClick={() => setConfirming(false)}
          >
            {t('reservation.cancelNo')}
          </button>
        </div>
      </div>
    );
  }

  return (
    <div className="mt-3">
      {serverError && (
        <p role="alert" className="mb-2 text-base text-red-600">
          {serverError}
        </p>
      )}
      <button
        type="button"
        className="font-medium text-red-700 underline"
        onClick={() => {
          setServerError(null);
          setConfirming(true);
        }}
      >
        {t('reservation.cancel')}
      </button>
    </div>
  );
}
