import { useState } from 'react';
import { useMutation } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { apiErrorCode } from '../../shared/api/errors';
import { answerDispute } from '../../shared/api/disputes';
import type { MyDonation } from '../../shared/api/myDonations';
import { Button } from '../../shared/ui/Button';

/**
 * Réclamation « j'étais sur place » reçue par le donateur (N3W-51) : une association dit être venue chercher le
 * don. Oui : la collecte est enregistrée (et la pénalité de l'association annulée). Non : la non-collecte reste.
 * onAnswered reçoit la réponse pour afficher la confirmation ; onFailed relit l'état après un refus du serveur.
 */
export function DisputeAnswer({
  donation,
  onAnswered,
  onFailed,
}: {
  donation: MyDonation;
  onAnswered: (confirmed: boolean) => void;
  onFailed: () => void;
}) {
  const { t } = useTranslation();
  const [error, setError] = useState<string | null>(null);

  const answer = useMutation({
    mutationFn: (confirm: boolean) => answerDispute(donation.disputeReservationId!, confirm),
    onSuccess: (_data, confirm) => onAnswered(confirm),
    onError: (e) => {
      const code = apiErrorCode(e);
      setError((code && t(`apiErrors.${code}`, { defaultValue: '' })) || t('apiErrors.UNKNOWN'));
      onFailed();
    },
  });

  return (
    <div className="mt-3 space-y-3 rounded-lg border border-brand bg-gray-50 p-3">
      <p className="text-base font-semibold">
        {t('donorDispute.question', { name: donation.disputeAssociationName })}
      </p>
      {donation.disputeReason && (
        <p className="text-sm text-gray-700">
          {t('donorDispute.reason', { reason: donation.disputeReason })}
        </p>
      )}
      {error && (
        <p role="alert" className="text-sm text-red-600">
          {error}
        </p>
      )}
      <div className="flex flex-wrap gap-2">
        <Button
          type="button"
          disabled={answer.isPending}
          onClick={() => {
            setError(null);
            answer.mutate(true);
          }}
        >
          {answer.isPending ? t('donorDispute.sending') : t('donorDispute.yes')}
        </Button>
        <Button
          type="button"
          variant="outline"
          disabled={answer.isPending}
          onClick={() => {
            setError(null);
            answer.mutate(false);
          }}
        >
          {t('donorDispute.no')}
        </Button>
      </div>
    </div>
  );
}
