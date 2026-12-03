import { Navigate } from 'react-router-dom';
import type { ReactNode } from 'react';
import { useSession } from './session';
import type { UserType } from '../api/types';

/** Redirige vers /login si non connecté ou si le rôle ne correspond pas. */
export function RequireRole({ role, children }: { role: UserType; children: ReactNode }) {
  const current = useSession((s) => s.role);
  if (current !== role) {
    return <Navigate to="/login" replace />;
  }
  return <>{children}</>;
}
