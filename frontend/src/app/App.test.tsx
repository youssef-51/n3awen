import { render, screen } from '@testing-library/react';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { MemoryRouter } from 'react-router-dom';
import '../shared/i18n/i18n';
import { useSession } from '../shared/auth/session';
import App from './App';

// Pas de vraie connexion WebSocket dans ces tests : seule la barre et l'accueil nous intéressent.
vi.mock('../shared/realtime/RealtimeNotifications', () => ({ default: () => null }));

function renderApp() {
  return render(
    <QueryClientProvider
      client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}
    >
      <MemoryRouter>
        <App />
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

afterEach(() => useSession.getState().signOut());

describe('App', () => {
  it("affiche la page d'accueil", () => {
    renderApp();
    expect(screen.getByRole('heading', { level: 1 })).toHaveTextContent(/peut nourrir/);
    expect(screen.getByRole('link', { name: 'N3awen' })).toBeInTheDocument();
  });

  it('propose « Se déconnecter » seulement à un utilisateur connecté', () => {
    const { unmount } = renderApp();
    expect(screen.queryByRole('button', { name: 'Se déconnecter' })).not.toBeInTheDocument();
    unmount();

    useSession.setState({ role: 'ADMIN', accessToken: 't', refreshToken: 'r' });
    renderApp();
    expect(screen.getByRole('button', { name: 'Se déconnecter' })).toBeInTheDocument();
  });

  it.each([
    ['DONOR', 'ACTIVE', 'Poster un don'],
    ['ADMIN', 'ACTIVE', 'Associations à valider'],
  ] as const)(
    "un %s connecté qui clique sur le logo n'arrive plus sur l'accueil visiteur mais sur sa page",
    async (role, status, heading) => {
      useSession.setState({ role, status, accessToken: 't', refreshToken: 'r' });
      renderApp();

      expect(await screen.findByRole('heading', { name: heading })).toBeInTheDocument();
      expect(screen.queryByText('Notre impact à Marrakech')).not.toBeInTheDocument();
      expect(screen.queryByRole('link', { name: 'Créer un compte' })).not.toBeInTheDocument();
    },
  );
});
