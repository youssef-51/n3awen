import { useState } from 'react';
import { useMutation } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { apiErrorCode } from '../../shared/api/errors';
import { openDispute } from '../../shared/api/disputes';
import { Button } from '../../shared/ui/Button';

const MAX_REASON = 1000;

/**
 * « J'étais sur place » (N3W-51) : l'association conteste une non-collecte dans les 24 h. Un premier clic ouvre un
 * petit formulaire (motif facultatif), l'envoi prévient le donateur. Le serveur décide si le bouton est permis
 * (canDispute) ; onDone relit la liste, aussi quand le serveur refuse (le délai vient peut-être de se terminer).
 */
export function DisputeButton({
  reservationId,
  onDone,
}: {
  reservationId: string;
  onDone: () => void;
}) {
  const { t } = useTranslation();
  const [open, setOpen] = useState(false);
  const [reason, setReason] = useState('');
  const [error, setError] = useState<string | null>(null);

  const send = useMutation({
    mutationFn: () => openDispute(reservationId, reason),
    onSuccess: () => {
      setOpen(false);
      onDone();
    },
    onError: (e) => {
      const code = apiErrorCode(e);
      setError((code && t(`apiErrors.${code}`, { defaultValue: '' })) || t('apiErrors.UNKNOWN'));
      onDone();
    },
  });

  if (!open) {
    return (
      <Button type="button" variant="outline" className="mt-2" onClick={() => setOpen(true)}>
        {t('reservationDispute.button')}
      </Button>
    );
  }

  return (
    <form
      className="mt-3 space-y-3 rounded-lg bg-gray-50 p-3"
      onSubmit={(e) => {
        e.preventDefault();
        setError(null);
        send.mutate();
      }}
    >
      <h3 className="text-base font-semibold">{t('reservationDispute.title')}</h3>
      <p className="text-sm text-gray-700">{t('reservationDispute.help')}</p>
      <label className="block space-y-1">
        <span className="text-sm font-medium">{t('reservationDispute.reasonLabel')}</span>
        <textarea
          className="w-full rounded-lg border p-2 text-base"
          rows={3}
          maxLength={MAX_REASON}
          value={reason}
          onChange={(e) => setReason(e.target.value)}
        />
      </label>
      {error && (
        <p role="alert" className="text-sm text-red-600">
          {error}
        </p>
      )}
      <div className="flex gap-2">
        <Button type="submit" disabled={send.isPending}>
          {send.isPending ? t('reservationDispute.sending') : t('reservationDispute.submit')}
        </Button>
        <Button type="button" variant="outline" onClick={() => setOpen(false)}>
          {t('reservationDispute.cancel')}
        </Button>
      </div>
    </form>
  );
}
