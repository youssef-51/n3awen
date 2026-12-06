import { Navigate } from 'react-router-dom';
import { useSession } from '../../shared/auth/session';
import AdminDashboard from './AdminDashboard';
import MyDashboard from './MyDashboard';

/** « Tableau de bord » : chaque profil voit son impact (US-27). */
export default function DashboardPage() {
  const role = useSession((s) => s.role);
  if (role === 'ADMIN') return <AdminDashboard />;
  if (role === 'DONOR' || role === 'ASSOCIATION') return <MyDashboard />;
  return <Navigate to="/login" replace />;
}
