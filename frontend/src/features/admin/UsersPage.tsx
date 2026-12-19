import { useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import {
  changeUserStatus,
  listUsers,
  type AdminUser,
  type ManagedStatus,
} from '../../shared/api/admin';
import { apiErrorCode } from '../../shared/api/errors';
import { Button } from '../../shared/ui/Button';

const TYPES: AdminUser['type'][] = ['DONOR', 'ASSOCIATION', 'ADMIN'];
const STATUSES: AdminUser['status'][] = [
  'PENDING',
  'ACTIVE',
  'REJECTED',
  'SUSPENDED',
  'BANNED',
  'DELETED',
];

/** Écran « Utilisateurs » (US-05) : lister les comptes, suspendre, bannir ou réactiver. */
export default function UsersPage() {
  const { t } = useTranslation();
  const [type, setType] = useState<AdminUser['type'] | ''>('');
  const [status, setStatus] = useState<AdminUser['status'] | ''>('');
  const [page, setPage] = useState(0);

  const { data, isLoading } = useQuery({
    queryKey: ['admin', 'users', type, status, page],
    queryFn: () => listUsers({ type: type || undefined, status: status || undefined, page }),
  });

  const items = data?.content ?? [];
  const totalPages = data?.totalPages ?? 0;

  return (
    <section className="mx-auto max-w-2xl space-y-4 p-6">
      <h1 className="text-2xl font-bold">{t('admin.users.title')}</h1>
      <p className="text-base text-gray-600">{t('admin.users.help')}</p>

      <div className="grid grid-cols-2 gap-3">
        <label className="block text-base font-medium">
          {t('admin.users.filterType')}
          <select
            value={type}
            onChange={(e) => {
              setType(e.target.value as AdminUser['type'] | '');
              setPage(0);
            }}
            className="mt-1 w-full rounded-lg border border-gray-300 p-2 text-base"
          >
            <option value="">{t('admin.users.all')}</option>
            {TYPES.map((v) => (
              <option key={v} value={v}>
                {t(`admin.users.type.${v}`)}
              </option>
            ))}
          </select>
        </label>
        <label className="block text-base font-medium">
          {t('admin.users.filterStatus')}
          <select
            value={status}
            onChange={(e) => {
              setStatus(e.target.value as AdminUser['status'] | '');
              setPage(0);
            }}
            className="mt-1 w-full rounded-lg border border-gray-300 p-2 text-base"
          >
            <option value="">{t('admin.users.all')}</option>
            {STATUSES.map((v) => (
              <option key={v} value={v}>
                {t(`admin.users.status.${v}`)}
              </option>
            ))}
          </select>
        </label>
      </div>

      {!isLoading && items.length === 0 && <p className="text-base">{t('admin.users.empty')}</p>}
      {items.map((u) => (
        <UserCard key={u.id} user={u} />
      ))}

      {totalPages > 1 && (
        <div className="flex items-center justify-between gap-2">
          <Button variant="outline" onClick={() => setPage((p) => p - 1)} disabled={page === 0}>
            {t('admin.users.previous')}
          </Button>
          <span className="text-base text-gray-600">
            {t('admin.users.pageOf', { page: page + 1, total: totalPages })}
          </span>
          <Button
            variant="outline"
            onClick={() => setPage((p) => p + 1)}
            disabled={page + 1 >= totalPages}
          >
            {t('admin.users.next')}
          </Button>
        </div>
      )}
    </section>
  );
}

function UserCard({ user: u }: { user: AdminUser }) {
  const { t } = useTranslation();
  const queryClient = useQueryClient();
  const [pending, setPending] = useState<'SUSPENDED' | 'BANNED' | null>(null);
  const [reason, setReason] = useState('');
  const [error, setError] = useState<string | null>(null);

  const mutation = useMutation({
    mutationFn: (target: ManagedStatus) =>
      changeUserStatus(u.id!, target, reason.trim() || undefined),
    onSuccess: () => {
      setPending(null);
      setReason('');
      return queryClient.invalidateQueries({ queryKey: ['admin', 'users'] });
    },
    onError: (e) => {
      const code = apiErrorCode(e);
      setError((code && t(`apiErrors.${code}`, { defaultValue: '' })) || t('apiErrors.UNKNOWN'));
      // 409 : le statut a changé entre-temps, la liste n'est plus à jour
      void queryClient.invalidateQueries({ queryKey: ['admin', 'users'] });
    },
  });

  const canSuspend = u.status === 'ACTIVE';
  const canReactivate = u.status === 'SUSPENDED';
  const canBan = u.status === 'ACTIVE' || u.status === 'SUSPENDED';
  const editable = u.type !== 'ADMIN';

  function confirm() {
    if (!pending) return;
    if (!reason.trim()) {
      setError(t('errors.required'));
      return;
    }
    setError(null);
    mutation.mutate(pending);
  }

  return (
    <article className="space-y-2 rounded-2xl border border-gray-200 bg-white p-4 shadow-sm">
      <div className="flex items-start justify-between gap-2">
        <h2 className="text-lg font-semibold">{u.legalName ?? u.name}</h2>
        <span className="rounded-full bg-gray-100 px-3 py-1 text-sm font-medium">
          {t(`admin.users.status.${u.status}`)}
        </span>
      </div>
      <p className="text-base text-gray-600">
        {t(`admin.users.type.${u.type}`)} · {u.email}
      </p>

      {editable && !pending && (canSuspend || canReactivate || canBan) && (
        <div className="grid grid-cols-2 gap-2">
          {canSuspend && (
            <Button
              variant="outline"
              onClick={() => {
                setError(null);
                setPending('SUSPENDED');
              }}
            >
              {t('admin.users.suspend')}
            </Button>
          )}
          {canReactivate && (
            <Button
              onClick={() => {
                setError(null);
                mutation.mutate('ACTIVE');
              }}
              disabled={mutation.isPending}
            >
              {t('admin.users.reactivate')}
            </Button>
          )}
          {canBan && (
            <Button
              variant="outline"
              onClick={() => {
                setError(null);
                setPending('BANNED');
              }}
            >
              {t('admin.users.ban')}
            </Button>
          )}
        </div>
      )}

      {pending && (
        <div className="space-y-2">
          <label htmlFor={`reason-${u.id}`} className="block text-base font-medium">
            {pending === 'BANNED' ? t('admin.users.reasonBan') : t('admin.users.reasonSuspend')}
          </label>
          <textarea
            id={`reason-${u.id}`}
            value={reason}
            onChange={(e) => setReason(e.target.value)}
            className="min-h-24 w-full rounded-lg border border-gray-300 p-3 text-base"
          />
          <div className="grid grid-cols-2 gap-2">
            <Button onClick={confirm} disabled={mutation.isPending}>
              {t('admin.confirm')}
            </Button>
            <Button
              variant="outline"
              onClick={() => {
                setPending(null);
                setError(null);
              }}
            >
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
