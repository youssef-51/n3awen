import { useState } from 'react';
import { useInfiniteQuery, useMutation, useQueryClient } from '@tanstack/react-query';
import { useNavigate } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import {
  listNotifications,
  markAllNotificationsRead,
  markNotificationRead,
} from '../../shared/api/notifications';
import { useSession } from '../../shared/auth/session';
import { isSoundMuted, setSoundMuted } from '../../shared/realtime/sound';
import { Button } from '../../shared/ui/Button';

const PAGE_SIZE = 20;

/**
 * Centre de notifications (US-23) : les plus récentes d'abord, les non lues en gras, lien vers le don concerné.
 * Les notifications reçues hors ligne sont là à la reconnexion : elles viennent de la base, pas du direct.
 */
export default function NotificationsPage() {
  const { t, i18n } = useTranslation();
  const navigate = useNavigate();
  const queryClient = useQueryClient();
  const role = useSession((s) => s.role);
  const [muted, setMuted] = useState(isSoundMuted);

  const { data, error, isLoading, hasNextPage, fetchNextPage, isFetchingNextPage, refetch } =
    useInfiniteQuery({
      queryKey: ['notifications', 'list'],
      queryFn: ({ pageParam }) => listNotifications(pageParam, PAGE_SIZE),
      initialPageParam: 0,
      getNextPageParam: (last) =>
        (last.page ?? 0) + 1 < (last.totalPages ?? 0) ? (last.page ?? 0) + 1 : undefined,
    });

  const refresh = () => queryClient.invalidateQueries({ queryKey: ['notifications'] });
  const markRead = useMutation({ mutationFn: markNotificationRead, onSuccess: refresh });
  const markAll = useMutation({ mutationFn: markAllNotificationsRead, onSuccess: refresh });

  const notifications = data?.pages.flatMap((page) => page.content ?? []) ?? [];
  const hasUnread = notifications.some((n) => !n.read);
  const formatDate = new Intl.DateTimeFormat(i18n.language, {
    dateStyle: 'medium',
    timeStyle: 'short',
  });

  /** Le don concerné : l'association ouvre sa fiche, le donateur retrouve ses dons (il n'a pas de fiche publique), l'admin la file « Signalements ». */
  const linkFor = (donationId?: string) => {
    if (!donationId) return null;
    if (role === 'ASSOCIATION') return `/donations/${donationId}`;
    if (role === 'DONOR') return '/me/donations';
    if (role === 'ADMIN') return '/admin/reports'; // don masqué automatiquement : à examiner
    return null;
  };

  const open = (id: string, read: boolean, target: string | null) => {
    if (!read) markRead.mutate(id);
    if (target) navigate(target);
  };

  return (
    <section className="mx-auto max-w-2xl space-y-4 p-4">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <h1 className="text-2xl font-bold">{t('notificationCenter.title')}</h1>
        <div className="flex items-center gap-3">
          <label className="flex items-center gap-1 text-sm text-gray-600">
            <input
              type="checkbox"
              checked={!muted}
              onChange={(e) => {
                setSoundMuted(!e.target.checked);
                setMuted(!e.target.checked);
              }}
            />
            {t('notificationCenter.sound')}
          </label>
          <Button
            type="button"
            variant="outline"
            disabled={!hasUnread || markAll.isPending}
            onClick={() => markAll.mutate()}
          >
            {t('notificationCenter.markAll')}
          </Button>
        </div>
      </div>

      {isLoading && <p className="text-gray-600">{t('notificationCenter.loading')}</p>}
      {error && (
        <div role="alert" className="space-y-2">
          <p>{t('notificationCenter.loadError')}</p>
          <Button type="button" variant="outline" onClick={() => void refetch()}>
            {t('notificationCenter.retry')}
          </Button>
        </div>
      )}
      {!isLoading && !error && notifications.length === 0 && (
        <p className="text-gray-600">{t('notificationCenter.empty')}</p>
      )}

      <ul className="space-y-2">
        {notifications.map((n) => {
          const target = linkFor(n.donationId);
          return (
            <li key={n.id}>
              <button
                type="button"
                data-unread={!n.read}
                onClick={() => open(n.id!, Boolean(n.read), target)}
                className={`w-full rounded-2xl border border-gray-200 bg-white p-4 shadow-sm text-start ${
                  n.read ? 'bg-white text-gray-700' : 'border-brand bg-green-50 font-bold'
                }`}
              >
                <span className="block">{n.title}</span>
                <span className={`block text-sm ${n.read ? '' : 'font-semibold'}`}>
                  {n.message}
                </span>
                <span className="mt-1 block text-xs font-normal text-gray-500">
                  {formatDate.format(new Date(n.createdAt!))}
                  {target && ` · ${t('notificationCenter.seeDonation')}`}
                </span>
              </button>
            </li>
          );
        })}
      </ul>

      {hasNextPage && (
        <Button
          type="button"
          variant="outline"
          disabled={isFetchingNextPage}
          onClick={() => void fetchNextPage()}
        >
          {t('notificationCenter.more')}
        </Button>
      )}
    </section>
  );
}
