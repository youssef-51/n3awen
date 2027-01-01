import { useQueryClient } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { useNavigate } from 'react-router-dom';
import { logout } from '../../shared/api/auth';
import { useSession } from '../../shared/auth/session';

/**
 * « Se déconnecter » : révoque le refresh token côté serveur (cookie), puis vide la session et tout ce qui est en cache
 * (le compte suivant ne doit rien voir de l'ancien). Un serveur injoignable ne doit jamais garder l'utilisateur
 * connecté : la session locale est fermée dans tous les cas.
 */
export function LogoutButton() {
  const { t } = useTranslation();
  const navigate = useNavigate();
  const queryClient = useQueryClient();

  async function signOutNow() {
    const { signOut } = useSession.getState();
    try {
      await logout(); // le refresh token est dans le cookie : le serveur le révoque et l'efface
    } catch {
      // Session expirée ou réseau coupé : on se déconnecte quand même ici.
    } finally {
      signOut(); // les notifications temps réel se ferment avec la session
      queryClient.clear();
      navigate('/login', { replace: true });
    }
  }

  return (
    <button
      type="button"
      onClick={() => void signOutNow()}
      className="rounded-full border border-red-700 px-3 whitespace-nowrap py-1.5 text-sm font-medium text-red-700 hover:bg-red-50 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-majorelle"
    >
      {t('auth.logout')}
    </button>
  );
}
