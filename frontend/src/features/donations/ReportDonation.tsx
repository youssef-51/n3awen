import { useState } from 'react';
import { useMutation } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { apiErrorCode } from '../../shared/api/errors';
import { reportDonation, type ReportReason } from '../../shared/api/reports';
import { Button } from '../../shared/ui/Button';

/** Motifs proposés selon le compte : l'association signale le don, le donateur signale l'association (US-28). */
const REASONS: Record<'ASSOCIATION' | 'DONOR', ReportReason[]> = {
  ASSOCIATION: ['PRODUIT_PERIME', 'INFORMATIONS_TROMPEUSES', 'AUTRE'],
  DONOR: ['ASSOCIATION_ABSENTE', 'REVENTE_SUSPECTEE', 'AUTRE'],
};

/** « Signaler » : un motif, un commentaire facultatif, et un seul signalement par don. */
export function ReportDonation({
  donationId,
  role,
}: {
  donationId: string;
  role: 'ASSOCIATION' | 'DONOR';
}) {
  const { t } = useTranslation();
  const [open, setOpen] = useState(false);
  const [reason, setReason] = useState<ReportReason | ''>('');
  const [comment, setComment] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [sent, setSent] = useState(false);

  const send = useMutation({
    mutationFn: () =>
      reportDonation(donationId, {
        reason: reason as ReportReason,
        comment: comment.trim() || undefined,
      }),
    onSuccess: () => {
      setSent(true);
      setOpen(false);
    },
    onError: (e) => {
      const code = apiErrorCode(e);
      setError((code && t(`apiErrors.${code}`, { defaultValue: '' })) || t('apiErrors.UNKNOWN'));
    },
  });

  if (sent) {
    return (
      <p role="status" className="text-base font-semibold text-green-800">
        {t('report.sent')}
      </p>
    );
  }
  if (!open) {
    return (
      <div className="space-y-2">
        <button
          type="button"
          className="text-base text-gray-700 underline"
          onClick={() => setOpen(true)}
        >
          {t('report.open')}
        </button>
        {error && (
          <p role="alert" className="text-base text-red-600">
            {error}
          </p>
        )}
      </div>
    );
  }

  return (
    <form
      className="space-y-3 rounded-xl border border-gray-200 p-4"
      onSubmit={(e) => {
        e.preventDefault();
        if (!reason) {
          setError(t('report.reasonRequired'));
          return;
        }
        setError(null);
        send.mutate();
      }}
    >
      <h2 className="text-lg font-semibold">{t('report.title')}</h2>
      <label className="block text-base font-medium">
        {t('report.reason')}
        <select
          value={reason}
          onChange={(e) => setReason(e.target.value as ReportReason | '')}
          className="mt-1 w-full rounded-lg border border-gray-300 p-2 text-base"
        >
          <option value="">{t('report.choose')}</option>
          {REASONS[role].map((value) => (
            <option key={value} value={value}>
              {t(`report.reasons.${value}`)}
            </option>
          ))}
        </select>
      </label>
      <label className="block text-base font-medium">
        {t('report.comment')}
        <textarea
          value={comment}
          maxLength={1000}
          onChange={(e) => setComment(e.target.value)}
          className="mt-1 min-h-24 w-full rounded-lg border border-gray-300 p-3 text-base"
        />
      </label>
      {error && (
        <p role="alert" className="text-base text-red-600">
          {error}
        </p>
      )}
      <div className="grid grid-cols-2 gap-2">
        <Button type="submit" disabled={send.isPending}>
          {t('report.send')}
        </Button>
        <Button
          type="button"
          variant="outline"
          onClick={() => {
            setOpen(false);
            setError(null);
          }}
        >
          {t('admin.cancel')}
        </Button>
      </div>
    </form>
  );
}
