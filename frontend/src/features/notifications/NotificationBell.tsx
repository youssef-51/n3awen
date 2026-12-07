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
      className="relative text-sm font-medium text-brand"
      aria-label={t('notificationCenter.navLabel', { count })}
    >
      {t('notificationCenter.nav')}
      {count > 0 && (
        <span
          data-testid="unread-badge"
          className="ms-1 inline-block min-w-5 rounded-full bg-red-600 px-1.5 text-center text-xs font-bold text-white"
        >
          {count > 99 ? '99+' : count}
        </span>
      )}
    </Link>
  );
}
