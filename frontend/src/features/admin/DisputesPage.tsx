import { useState } from 'react';
import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import {
  listPendingDisputes,
  resolveDispute,
  type PendingDispute,
} from '../../shared/api/disputes';
import { apiErrorCode } from '../../shared/api/errors';
import { Button } from '../../shared/ui/Button';
import { Pager } from '../../shared/ui/Pager';

const PAGE_SIZE = 20;

/**
 * Écran « Réclamations » (N3W-51) : les réclamations « j'étais sur place » en attente, les plus anciennes d'abord.
 * L'administrateur donne raison à l'association (collecte enregistrée, pénalité annulée) ou maintient la
 * non-collecte ; la décision est tracée dans le journal d'administration.
 */
export default function DisputesPage() {
  const { t } = useTranslation();
  const [page, setPage] = useState(0);
  const { data, isLoading, isFetching } = useQuery({
    queryKey: ['admin', 'disputes', page],
    queryFn: () => listPendingDisputes(page, PAGE_SIZE),
    placeholderData: keepPreviousData,
  });

  if (isLoading) return null;
  const items = data?.content ?? [];

  return (
    <section className="mx-auto max-w-2xl space-y-4 p-6">
      <h1 className="text-2xl font-bold">{t('admin.disputes.title')}</h1>
      <p className="text-base text-gray-600">{t('admin.disputes.help')}</p>
      {items.length === 0 && <p className="text-base">{t('admin.disputes.empty')}</p>}
      {items.map((d) => (
        <DisputeCard key={d.reservationId} dispute={d} />
      ))}
      <Pager
        page={page}
        totalPages={data?.totalPages ?? 0}
        onChange={setPage}
        disabled={isFetching}
      />
    </section>
  );
}

function DisputeCard({ dispute: d }: { dispute: PendingDispute }) {
  const { t, i18n } = useTranslation();
  const queryClient = useQueryClient();
  const [error, setError] = useState<string | null>(null);
  const format = new Intl.DateTimeFormat(i18n.language, {
    dateStyle: 'medium',
    timeStyle: 'short',
  });

  const resolve = useMutation({
    mutationFn: (accept: boolean) => resolveDispute(d.reservationId!, accept),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ['admin', 'disputes'] }),
    onError: (e) => {
      const code = apiErrorCode(e);
      setError((code && t(`apiErrors.${code}`, { defaultValue: '' })) || t('apiErrors.UNKNOWN'));
      // 409 : le donateur vient de répondre, la liste n'est plus à jour
      void queryClient.invalidateQueries({ queryKey: ['admin', 'disputes'] });
    },
  });

  return (
    <article className="space-y-2 rounded-2xl border border-gray-200 bg-white p-4 shadow-sm">
      <h2 className="text-lg font-semibold">{d.donationTitle}</h2>
      <p className="text-base">
        {t('admin.disputes.who', { association: d.associationName, donor: d.donorName })}
      </p>
      <p className="text-sm text-gray-600">
        {t('admin.disputes.deadline', { date: format.format(new Date(d.expiresAt!)) })} ·{' '}
        {t('admin.disputes.filedAt', { date: format.format(new Date(d.disputedAt!)) })}
      </p>
      <p className="text-base">{d.reason ?? t('admin.disputes.noReason')}</p>
      <div className="flex flex-wrap gap-2">
        <Button onClick={() => resolve.mutate(true)} disabled={resolve.isPending}>
          {t('admin.disputes.accept')}
        </Button>
        <Button
          variant="outline"
          onClick={() => resolve.mutate(false)}
          disabled={resolve.isPending}
        >
          {t('admin.disputes.reject')}
        </Button>
      </div>
      {error && (
        <p role="alert" className="text-base text-red-600">
          {error}
        </p>
      )}
    </article>
  );
}
