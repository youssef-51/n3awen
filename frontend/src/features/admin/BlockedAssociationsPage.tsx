import { useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import {
  liftBlock,
  listBlockedAssociations,
  type BlockedAssociation,
} from '../../shared/api/admin';
import { apiErrorCode } from '../../shared/api/errors';
import { Button } from '../../shared/ui/Button';

/** Trois blocages en 90 jours : le serveur ne bloque plus seul, l'admin décide d'une suspension (CDC 6.8). */
const REPEAT_THRESHOLD = 3;

/** Écran « Blocages » (N3W-28) : associations bloquées après 3 non-collectes, avec levée anticipée. */
export default function BlockedAssociationsPage() {
  const { t } = useTranslation();
  const { data, isLoading } = useQuery({
    queryKey: ['admin', 'blocked'],
    queryFn: listBlockedAssociations,
  });

  if (isLoading) return null;
  const items = data ?? [];

  return (
    <section className="mx-auto max-w-2xl space-y-4 p-6">
      <h1 className="text-2xl font-bold">{t('admin.blocked.title')}</h1>
      <p className="text-base text-gray-600">{t('admin.blocked.help')}</p>
      {items.length === 0 && <p className="text-base">{t('admin.blocked.empty')}</p>}
      {items.map((a) => (
        <BlockedCard key={a.id} association={a} />
      ))}
    </section>
  );
}

function BlockedCard({ association: a }: { association: BlockedAssociation }) {
  const { t, i18n } = useTranslation();
  const queryClient = useQueryClient();
  const [error, setError] = useState<string | null>(null);

  const mutation = useMutation({
    mutationFn: () => liftBlock(a.id!),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ['admin', 'blocked'] }),
    onError: (e) => {
      const code = apiErrorCode(e);
      setError((code && t(`apiErrors.${code}`, { defaultValue: '' })) || t('apiErrors.UNKNOWN'));
      // 409 : le blocage vient de se terminer, la liste n'est plus à jour
      void queryClient.invalidateQueries({ queryKey: ['admin', 'blocked'] });
    },
  });

  const date = a.blockedUntil ? new Date(a.blockedUntil).toLocaleString(i18n.language) : '';
  const recent = a.recentBlocks ?? 0;

  return (
    <article className="space-y-2 rounded-2xl border border-gray-200 bg-white p-4 shadow-sm">
      <h2 className="text-lg font-semibold">{a.name}</h2>
      <p className="text-base">{t('admin.blocked.until', { date })}</p>
      <p className="text-base text-gray-600">{t('admin.blocked.recent', { count: recent })}</p>
      {recent >= REPEAT_THRESHOLD && (
        <p role="note" className="text-base font-medium text-red-600">
          {t('admin.blocked.repeat')}
        </p>
      )}
      <Button variant="outline" onClick={() => mutation.mutate()} disabled={mutation.isPending}>
        {t('admin.blocked.lift')}
      </Button>
      {error && (
        <p role="alert" className="text-base text-red-600">
          {error}
        </p>
      )}
    </article>
  );
}
