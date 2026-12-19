import { render, screen, within } from '@testing-library/react';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { MemoryRouter } from 'react-router-dom';
import '../shared/i18n/i18n';
import { useSession } from '../shared/auth/session';
import App from './App';

// Pas de vraie connexion WebSocket dans ces tests : seule la barre et l'accueil nous intéressent.
vi.mock('../shared/realtime/RealtimeNotifications', () => ({ default: () => null }));

describe('App', () => {
  it("affiche la page d'accueil", () => {
    render(
      <MemoryRouter>
        <App />
      </MemoryRouter>,
    );
    expect(screen.getByRole('heading', { level: 1 })).toHaveTextContent('N3awen');
  });

  it('propose « Se déconnecter » seulement à un utilisateur connecté', () => {
    const view = () => (
      <QueryClientProvider client={new QueryClient()}>
        <MemoryRouter>
          <App />
        </MemoryRouter>
      </QueryClientProvider>
    );
    const { unmount } = render(view());
    expect(screen.queryByRole('button', { name: 'Se déconnecter' })).not.toBeInTheDocument();
    unmount();

    useSession.setState({ role: 'ADMIN', accessToken: 't', refreshToken: 'r' });
    render(view());
    expect(screen.getByRole('button', { name: 'Se déconnecter' })).toBeInTheDocument();
    useSession.getState().signOut();
  });

  it.each([
    ['DONOR', 'Poster un don'],
    ['ASSOCIATION', 'Carte des dons'],
    ['ADMIN', 'Associations à valider'],
  ] as const)(
    "page d'accueil d'un %s connecté : ses raccourcis, plus « Se connecter » ni « Créer un compte »",
    (role, shortcut) => {
      useSession.setState({ role, accessToken: 't', refreshToken: 'r' });
      render(
        <QueryClientProvider client={new QueryClient()}>
          <MemoryRouter>
            <App />
          </MemoryRouter>
        </QueryClientProvider>,
      );
      const main = screen.getByRole('main');
      expect(within(main).getByRole('link', { name: shortcut })).toBeInTheDocument();
      expect(within(main).queryByRole('link', { name: 'Se connecter' })).not.toBeInTheDocument();
      expect(within(main).queryByRole('link', { name: 'Créer un compte' })).not.toBeInTheDocument();
      useSession.getState().signOut();
    },
  );

  it("garde « Se connecter » et « Créer un compte » sur l'accueil d'un visiteur", () => {
    render(
      <MemoryRouter>
        <App />
      </MemoryRouter>,
    );
    const main = screen.getByRole('main');
    expect(within(main).getByRole('link', { name: 'Se connecter' })).toBeInTheDocument();
    expect(within(main).getByRole('link', { name: 'Créer un compte' })).toBeInTheDocument();
  });
});
