import { Navigate, Route, Routes } from 'react-router-dom';
import { AppShell } from './AppShell';
import LoginPage from '../features/auth/LoginPage';
import RegisterPage from '../features/auth/RegisterPage';
import ConfirmEmailPage from '../features/auth/ConfirmEmailPage';
import ForgotPasswordPage from '../features/auth/ForgotPasswordPage';
import ResetPasswordPage from '../features/auth/ResetPasswordPage';
import VerificationPage from '../features/association/VerificationPage';
import AssociationsToValidatePage from '../features/admin/AssociationsToValidatePage';
import BlockedAssociationsPage from '../features/admin/BlockedAssociationsPage';
import DisputesPage from '../features/admin/DisputesPage';
import ReportsPage from '../features/admin/ReportsPage';
import UsersPage from '../features/admin/UsersPage';
import DashboardPage from '../features/dashboard/DashboardPage';
import HomePage from '../features/home/HomePage';
import LeaderboardPage from '../features/leaderboard/LeaderboardPage';
import ProfilePage from '../features/profile/ProfilePage';
import DonationDetailPage from '../features/donations/DonationDetailPage';
import MyDonationsPage from '../features/donations/MyDonationsPage';
import DonationMapPage from '../features/donations/DonationMapPage';
import PostDonationPage from '../features/donations/PostDonationPage';
import ReservationPage from '../features/reservations/ReservationPage';
import MyReservationsPage from '../features/reservations/MyReservationsPage';
import NotificationsPage from '../features/notifications/NotificationsPage';
import { landingPath } from '../shared/auth/landing';
import { RequireRole } from '../shared/auth/RequireRole';
import { useSession } from '../shared/auth/session';
import RealtimeNotifications from '../shared/realtime/RealtimeNotifications';
import Toasts from '../shared/realtime/Toasts';

function Placeholder({ name }: { name: string }) {
  return <p className="p-6 text-center text-gray-500">{name} — à implémenter</p>;
}

export default function App() {
  const role = useSession((s) => s.role);
  const status = useSession((s) => s.status);

  return (
    <AppShell>
      {(role === 'ASSOCIATION' || role === 'DONOR') && <RealtimeNotifications />}
      <main>
        <Routes>
          <Route
            path="/"
            element={role ? <Navigate to={landingPath(role, status)} replace /> : <HomePage />}
          />
          <Route path="/login" element={<LoginPage />} />
          <Route path="/register" element={<RegisterPage />} />
          <Route path="/confirm-email" element={<ConfirmEmailPage />} />
          <Route path="/forgot-password" element={<ForgotPasswordPage />} />
          <Route path="/reset-password" element={<ResetPasswordPage />} />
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
    </AppShell>
  );
}
