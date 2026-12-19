import { useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import {
  decideVerification,
  getDocumentUrl,
  listAssociationsToValidate,
  type AdminAssociation,
  type VerificationDecision,
} from '../../shared/api/admin';
import { apiErrorCode } from '../../shared/api/errors';
import { Button } from '../../shared/ui/Button';

/** Écran « Associations à valider » (US-03) : examiner le dossier puis valider, refuser ou demander un complément. */
export default function AssociationsToValidatePage() {
  const { t } = useTranslation();
  const { data, isLoading } = useQuery({
    queryKey: ['admin', 'associations'],
    queryFn: listAssociationsToValidate,
  });

  if (isLoading) return null;
  const items = data?.content ?? [];

  return (
    <section className="mx-auto max-w-2xl space-y-4 p-6">
      <h1 className="text-2xl font-bold">{t('admin.toValidateTitle')}</h1>
      {items.length === 0 && (
        <p className="text-base text-gray-600">{t('admin.nothingToValidate')}</p>
      )}
      {items.map((a) => (
        <DossierCard key={a.id} association={a} />
      ))}
    </section>
  );
}

function DossierCard({ association: a }: { association: AdminAssociation }) {
  const { t } = useTranslation();
  const queryClient = useQueryClient();
  const [pending, setPending] = useState<VerificationDecision | null>(null);
  const [reason, setReason] = useState('');
  const [error, setError] = useState<string | null>(null);

  const mutation = useMutation({
    mutationFn: (decision: VerificationDecision) =>
      decideVerification(a.id!, decision, decision === 'APPROVED' ? undefined : reason),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ['admin', 'associations'] }),
    onError: (e) => {
      const code = apiErrorCode(e);
      setError((code && t(`apiErrors.${code}`, { defaultValue: '' })) || t('apiErrors.UNKNOWN'));
    },
  });

  async function openScan() {
    const url = await getDocumentUrl(a.id!);
    window.open(url, '_blank', 'noopener');
  }

  function choose(decision: VerificationDecision) {
    setError(null);
    if (decision === 'APPROVED') {
      mutation.mutate(decision);
    } else {
      setPending(decision);
    }
  }

  function confirm() {
    if (!pending) return;
    if (!reason.trim()) {
      setError(t('errors.required'));
      return;
    }
    mutation.mutate(pending);
  }

  return (
    <article className="space-y-3 rounded-2xl border border-gray-200 bg-white p-4 shadow-sm">
      <h2 className="text-lg font-semibold">{a.legalName}</h2>
      <dl className="grid grid-cols-[auto_1fr] gap-x-3 gap-y-1 text-base">
        <dt className="text-gray-600">{t('verification.registrationNumber')}</dt>
        <dd>{a.registrationNumber}</dd>
        <dt className="text-gray-600">{t('verification.registrationDate')}</dt>
        <dd>{a.registrationDate}</dd>
        <dt className="text-gray-600">{t('verification.managerName')}</dt>
        <dd>
          {a.managerName} — {a.managerPhone}
        </dd>
        <dt className="text-gray-600">{t('verification.distributionAddress')}</dt>
        <dd>{a.distributionAddress}</dd>
        <dt className="text-gray-600">{t('auth.email')}</dt>
        <dd>{a.email}</dd>
      </dl>

      <Button variant="outline" onClick={openScan}>
        {t('admin.viewScan')}
      </Button>

      {!pending && (
        <div className="grid grid-cols-3 gap-2">
          <Button onClick={() => choose('APPROVED')} disabled={mutation.isPending}>
            {t('admin.approve')}
          </Button>
          <Button variant="outline" onClick={() => choose('MORE_INFO')}>
            {t('admin.moreInfo')}
          </Button>
          <Button variant="outline" onClick={() => choose('REJECTED')}>
            {t('admin.reject')}
          </Button>
        </div>
      )}

      {pending && (
        <div className="space-y-2">
          <label htmlFor={`reason-${a.id}`} className="block text-base font-medium">
            {t('admin.reasonLabel')}
          </label>
          <textarea
            id={`reason-${a.id}`}
            value={reason}
            onChange={(e) => setReason(e.target.value)}
            className="min-h-24 w-full rounded-lg border border-gray-300 p-3 text-base"
          />
          <div className="grid grid-cols-2 gap-2">
            <Button onClick={confirm} disabled={mutation.isPending}>
              {t('admin.confirm')}
            </Button>
            <Button variant="outline" onClick={() => setPending(null)}>
              {t('admin.cancel')}
            </Button>
          </div>
        </div>
      )}

      {error && (
        <p role="alert" className="text-base text-red-600">
          {error}
        </p>
      )}
    </article>
  );
}
