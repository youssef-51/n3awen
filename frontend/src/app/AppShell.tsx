import clsx from 'clsx';
import type { ReactNode } from 'react';
import { Link, NavLink } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import { LogoutButton } from '../features/auth/LogoutButton';
import { NotificationBell } from '../features/notifications/NotificationBell';
import { updateProfile } from '../shared/api/profile';
import { setLanguage } from '../shared/i18n/i18n';
import { useSession } from '../shared/auth/session';
import logoMark from '../assets/brand/logo-mark.png';
import { InstallPrompt } from './InstallPrompt';
import { RoleBanner } from './RoleBanner';

interface NavItem {
  to: string;
  label: string;
}

const FOCUS =
  'focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-majorelle';

/** Menu de l'utilisateur connecté : le travail du rôle d'abord, puis les pages communes. */
function useNavItems(): NavItem[] {
  const { t } = useTranslation();
  const role = useSession((s) => s.role);
  if (!role) return [];

  const common: NavItem[] = [
    { to: '/dashboard', label: t('dashboard.nav') },
    { to: '/leaderboard', label: t('leaderboard.nav') },
    { to: '/profile', label: t('profile.nav') },
  ];
  if (role === 'DONOR') {
    return [
      { to: '/donations/new', label: t('donation.postTitle') },
      { to: '/me/donations', label: t('myDonations.title') },
      ...common,
    ];
  }
  if (role === 'ASSOCIATION') {
    return [
      { to: '/donations', label: t('map.title') },
      { to: '/me/reservations', label: t('myReservations.nav') },
      ...common,
    ];
  }
  return [
    { to: '/admin/associations', label: t('admin.navToValidate') },
    { to: '/admin/blocks', label: t('admin.navBlocked') },
    { to: '/admin/disputes', label: t('admin.navDisputes') },
    { to: '/admin/users', label: t('admin.navUsers') },
    { to: '/admin/reports', label: t('admin.navReports') },
    ...common,
  ];
}

/**
 * Coque commune des pages : en-tête collant (marque, notifications, langue, déconnexion) et, pour un utilisateur
 * connecté, une barre de menu qui défile à l'horizontale sur mobile. L'onglet actif est souligné par un fond
 * plein (et aria-current), jamais par la couleur seule.
 */
export function AppShell({ children }: { children: ReactNode }) {
  const { t, i18n } = useTranslation();
  const role = useSession((s) => s.role);
  const items = useNavItems();
  const next = i18n.language === 'ar' ? 'fr' : 'ar';

  return (
    <div className={clsx('min-h-screen', role ? 'bg-mist' : 'bg-white')}>
      <header className="sticky top-0 z-20 border-b border-gray-200 bg-white/95 backdrop-blur">
        <div className="mx-auto flex max-w-6xl items-center gap-3 px-4 py-2.5">
          <Link
            to="/"
            aria-label={t('app.title')}
            className={clsx(
              'font-display flex items-center gap-2 text-2xl font-bold tracking-tight text-brand',
              FOCUS,
            )}
          >
            <img src={logoMark} alt="" className="h-9 w-auto" />
            {/* Sur 360 px, le logo seul : le nom ne tient pas à côté de la cloche, de la langue et de la déconnexion */}
            <span className="hidden min-[420px]:inline">N3awen</span>
          </Link>
          <div className="ms-auto flex items-center gap-1 sm:gap-3">
            {role && <NotificationBell />}
            <button
              onClick={() => {
                setLanguage(next);
                // Connecté : la langue est mémorisée dans le profil (locale), pour la retrouver sur un autre appareil.
                if (role) void updateProfile({ locale: next }).catch(() => undefined);
              }}
              className={clsx(
                'rounded-full px-3 py-1.5 text-sm text-gray-700 hover:bg-mist',
                FOCUS,
              )}
            >
              {next === 'ar' ? 'العربية' : 'Français'}
            </button>
            {role && <LogoutButton />}
          </div>
        </div>
        {items.length > 0 && (
          <nav aria-label={t('app.menu')} className="mx-auto max-w-6xl overflow-x-auto px-4 pb-2.5">
            <ul className="flex w-max gap-1.5">
              {items.map((item) => (
                <li key={item.to}>
                  <NavLink
                    to={item.to}
                    className={({ isActive }) =>
                      clsx(
                        'block rounded-full px-4 py-2 text-sm font-semibold whitespace-nowrap',
                        FOCUS,
                        isActive ? 'bg-ink text-white' : 'text-ink hover:bg-mist',
                      )
                    }
                  >
                    {item.label}
                  </NavLink>
                </li>
              ))}
            </ul>
          </nav>
        )}
      </header>
      <InstallPrompt />
      {role && <RoleBanner />}
      {children}
    </div>
  );
}
