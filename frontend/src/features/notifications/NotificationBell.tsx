import { useQuery } from '@tanstack/react-query';
import { Link } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import { getUnreadCount } from '../../shared/api/notifications';

/**
 * Cloche de l'en-tête avec le nombre de notifications non lues. La clé commence par « notifications » : chaque
 * message temps réel (qui relit ces écrans) met aussi la pastille à jour.
 */
export function NotificationBell() {
  const { t } = useTranslation();
  const { data: count = 0 } = useQuery({
    queryKey: ['notifications', 'unread-count'],
    queryFn: getUnreadCount,
    // Filet de sécurité si la connexion temps réel est coupée.
    refetchInterval: 60_000,
  });

  return (
    <Link
      to="/notifications"
      className="relative flex items-center gap-1.5 rounded-full px-3 py-1.5 text-sm font-medium text-ink hover:bg-mist focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-majorelle"
      aria-label={t('notificationCenter.navLabel', { count })}
    >
      <svg
        aria-hidden="true"
        viewBox="0 0 24 24"
        className="h-5 w-5"
        fill="none"
        stroke="currentColor"
        strokeWidth="2"
        strokeLinecap="round"
        strokeLinejoin="round"
      >
        <path d="M6 9a6 6 0 0112 0c0 6 2.500 7.500 2.500 7.500h-17S6 15 6 9z" />
        <path d="M10 20a2 2 0 004 0" />
      </svg>
      <span className="hidden sm:inline">{t('notificationCenter.nav')}</span>
      {count > 0 && (
        <span
          data-testid="unread-badge"
          className="inline-block min-w-5 rounded-full bg-red-600 px-1.5 text-center text-xs font-bold text-white"
        >
          {count > 99 ? '99+' : count}
        </span>
      )}
    </Link>
  );
}
