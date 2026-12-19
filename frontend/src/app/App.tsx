import { Link, Navigate, Route, Routes } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import { setLanguage } from '../shared/i18n/i18n';
import LoginPage from '../features/auth/LoginPage';
import RegisterPage from '../features/auth/RegisterPage';
import VerificationPage from '../features/association/VerificationPage';
import AssociationsToValidatePage from '../features/admin/AssociationsToValidatePage';
import BlockedAssociationsPage from '../features/admin/BlockedAssociationsPage';
import DisputesPage from '../features/admin/DisputesPage';
import ReportsPage from '../features/admin/ReportsPage';
import UsersPage from '../features/admin/UsersPage';
import DashboardPage from '../features/dashboard/DashboardPage';
import LeaderboardPage from '../features/leaderboard/LeaderboardPage';
import ProfilePage from '../features/profile/ProfilePage';
import DonationDetailPage from '../features/donations/DonationDetailPage';
import MyDonationsPage from '../features/donations/MyDonationsPage';
import DonationMapPage from '../features/donations/DonationMapPage';
import PostDonationPage from '../features/donations/PostDonationPage';
import ReservationPage from '../features/reservations/ReservationPage';
import MyReservationsPage from '../features/reservations/MyReservationsPage';
import { LogoutButton } from '../features/auth/LogoutButton';
import { NotificationBell } from '../features/notifications/NotificationBell';
import NotificationsPage from '../features/notifications/NotificationsPage';
import { RequireRole } from '../shared/auth/RequireRole';
import { useSession } from '../shared/auth/session';
import RealtimeNotifications from '../shared/realtime/RealtimeNotifications';
import Toasts from '../shared/realtime/Toasts';

/** Raccourcis de la page d'accueil d'un utilisateur connecté, selon son rôle (la barre du haut reste complète). */
const HOME_LINKS = {
  DONOR: [
    { to: '/donations/new', label: 'myDonations.post' },
    { to: '/me/donations', label: 'myDonations.title' },
  ],
  ASSOCIATION: [
    { to: '/donations', label: 'home.donationMap' },
    { to: '/me/reservations', label: 'myReservations.nav' },
    { to: '/association/verification', label: 'home.verification' },
  ],
  ADMIN: [
    { to: '/admin/associations', label: 'admin.navToValidate' },
    { to: '/dashboard', label: 'dashboard.nav' },
  ],
} as const;

function Home() {
  const { t } = useTranslation();
  const role = useSession((s) => s.role);
  return (
    <section className="mx-auto max-w-3xl p-6 text-center">
      <h1 className="text-3xl font-bold text-brand">{t('app.title')}</h1>
      <p className="mt-3 text-gray-600">{t('app.tagline')}</p>
      <div className="mt-8 flex flex-wrap justify-center gap-3">
        {role ? (
          HOME_LINKS[role].map((link, index) => (
            <Link
              key={link.to}
              to={link.to}
              className={
                index === 0
                  ? 'rounded-lg bg-brand px-4 py-2 text-white hover:bg-brand-dark'
                  : 'rounded-lg border border-brand px-4 py-2 text-brand'
              }
            >
              {t(link.label)}
            </Link>
          ))
        ) : (
          <>
            <Link
              to="/login"
              className="rounded-lg bg-brand px-4 py-2 text-white hover:bg-brand-dark"
            >
              {t('auth.login')}
            </Link>
            <Link to="/register" className="rounded-lg border border-brand px-4 py-2 text-brand">
              {t('auth.register')}
            </Link>
          </>
        )}
      </div>
    </section>
  );
}

function Placeholder({ name }: { name: string }) {
  return <p className="p-6 text-center text-gray-500">{name} — à implémenter</p>;
}

export default function App() {
  const { t, i18n } = useTranslation();
  const role = useSession((s) => s.role);
  const next = i18n.language === 'ar' ? 'fr' : 'ar';

  return (
    <div className="min-h-screen bg-white">
      <header className="flex items-center justify-between border-b px-4 py-3">
        <Link to="/" className="text-xl font-bold text-brand">
          N3awen
        </Link>
        {role === 'DONOR' && (
          <Link to="/me/donations" className="text-sm font-medium text-brand">
            {t('myDonations.title')}
          </Link>
        )}
        {role === 'ASSOCIATION' && (
          <Link to="/me/reservations" className="text-sm font-medium text-brand">
            {t('myReservations.nav')}
          </Link>
        )}
        {role === 'ADMIN' && (
          <>
            <Link to="/admin/associations" className="text-sm font-medium text-brand">
              {t('admin.navToValidate')}
            </Link>
            <Link to="/admin/blocks" className="text-sm font-medium text-brand">
              {t('admin.navBlocked')}
            </Link>
            <Link to="/admin/disputes" className="text-sm font-medium text-brand">
              {t('admin.navDisputes')}
            </Link>
            <Link to="/admin/users" className="text-sm font-medium text-brand">
              {t('admin.navUsers')}
            </Link>
            <Link to="/admin/reports" className="text-sm font-medium text-brand">
              {t('admin.navReports')}
            </Link>
          </>
        )}
        {role && <NotificationBell />}
        {role && (
          <Link to="/dashboard" className="text-sm font-medium text-brand">
            {t('dashboard.nav')}
          </Link>
        )}
        {role && (
          <Link to="/leaderboard" className="text-sm font-medium text-brand">
            {t('leaderboard.nav')}
          </Link>
        )}
        {role && (
          <Link to="/profile" className="text-sm font-medium text-brand">
            {t('profile.nav')}
          </Link>
        )}
        <button onClick={() => setLanguage(next)} className="text-sm text-gray-600">
          {next === 'ar' ? 'العربية' : 'Français'}
        </button>
        {role && <LogoutButton />}
      </header>
      {(role === 'ASSOCIATION' || role === 'DONOR') && <RealtimeNotifications />}
      <main>
        <Routes>
          <Route path="/" element={<Home />} />
          <Route path="/login" element={<LoginPage />} />
          <Route path="/register" element={<RegisterPage />} />
          <Route
            path="/association/verification"
            element={
              <RequireRole role="ASSOCIATION">
                <VerificationPage />
              </RequireRole>
            }
          />
          <Route
            path="/donations/new"
            element={
              <RequireRole role="DONOR">
                <PostDonationPage />
              </RequireRole>
            }
          />
          <Route
            path="/me/donations"
            element={
              <RequireRole role="DONOR">
                <MyDonationsPage />
              </RequireRole>
            }
          />
          <Route
            path="/donations"
            element={
              <RequireRole role="ASSOCIATION">
                <DonationMapPage />
              </RequireRole>
            }
          />
          <Route
            path="/donations/:id"
            element={
              <RequireRole role="ASSOCIATION">
                <DonationDetailPage />
              </RequireRole>
            }
          />
          <Route
            path="/me/reservations"
            element={
              <RequireRole role="ASSOCIATION">
                <MyReservationsPage />
              </RequireRole>
            }
          />
          <Route
            path="/reservations/:id"
            element={
              <RequireRole role="ASSOCIATION">
                <ReservationPage />
              </RequireRole>
            }
          />
          <Route
            path="/notifications"
            element={role ? <NotificationsPage /> : <Navigate to="/login" replace />}
          />
          <Route path="/dashboard" element={<DashboardPage />} />
          <Route path="/leaderboard" element={<LeaderboardPage />} />
          <Route path="/profile" element={<ProfilePage />} />
          <Route
            path="/admin/associations"
            element={
              <RequireRole role="ADMIN">
                <AssociationsToValidatePage />
              </RequireRole>
            }
          />
          <Route
            path="/admin/blocks"
            element={
              <RequireRole role="ADMIN">
                <BlockedAssociationsPage />
              </RequireRole>
            }
          />
          <Route
            path="/admin/disputes"
            element={
              <RequireRole role="ADMIN">
                <DisputesPage />
              </RequireRole>
            }
          />
          <Route
            path="/admin/users"
            element={
              <RequireRole role="ADMIN">
                <UsersPage />
              </RequireRole>
            }
          />
          <Route
            path="/admin/reports"
            element={
              <RequireRole role="ADMIN">
                <ReportsPage />
              </RequireRole>
            }
          />
          <Route path="/admin/*" element={<Placeholder name="Back-office" />} />
          <Route path="*" element={<Placeholder name="Page introuvable" />} />
        </Routes>
      </main>
      <Toasts />
    </div>
  );
}
