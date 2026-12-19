import { render, screen, within } from '@testing-library/react';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { MemoryRouter } from 'react-router-dom';
import '../shared/i18n/i18n';
import { useSession } from '../shared/auth/session';
import { AppShell } from './AppShell';

function renderShell(path: string) {
  return render(
    <QueryClientProvider
      client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}
    >
      <MemoryRouter initialEntries={[path]}>
        <AppShell>
          <p>contenu</p>
        </AppShell>
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

afterEach(() => useSession.getState().signOut());

describe('AppShell', () => {
  it('ne montre aucun menu à un visiteur', () => {
    renderShell('/');
    expect(screen.queryByRole('navigation', { name: 'Menu principal' })).not.toBeInTheDocument();
    expect(screen.getByText('contenu')).toBeInTheDocument();
  });

  it('montre au donateur ses pages et marque la page courante', () => {
    useSession.setState({ role: 'DONOR', status: 'ACTIVE', accessToken: 't' });
    renderShell('/me/donations');

    const nav = screen.getByRole('navigation', { name: 'Menu principal' });
    const links = within(nav).getAllByRole('link');
    expect(links.map((link) => link.getAttribute('href'))).toEqual([
      '/donations/new',
      '/me/donations',
      '/dashboard',
      '/leaderboard',
      '/profile',
    ]);
    expect(within(nav).getByRole('link', { name: 'Mes dons' })).toHaveAttribute(
      'aria-current',
      'page',
    );
  });

  it("montre à l'association la carte des dons et ses collectes", () => {
    useSession.setState({ role: 'ASSOCIATION', status: 'ACTIVE', accessToken: 't' });
    renderShell('/donations');

    const nav = screen.getByRole('navigation', { name: 'Menu principal' });
    expect(within(nav).getAllByRole('link')[0]).toHaveAttribute('href', '/donations');
    expect(within(nav).getByRole('link', { name: 'Mes collectes' })).toBeInTheDocument();
  });

  it("montre à l'admin les pages de modération", () => {
    useSession.setState({ role: 'ADMIN', status: 'ACTIVE', accessToken: 't' });
    renderShell('/admin/users');

    const nav = screen.getByRole('navigation', { name: 'Menu principal' });
    expect(within(nav).getByRole('link', { name: 'Utilisateurs' })).toHaveAttribute(
      'aria-current',
      'page',
    );
    expect(within(nav).getAllByRole('link')).toHaveLength(8);
  });

  it("n'affiche le bandeau que sur les pages d'accueil de l'espace", () => {
    useSession.setState({ role: 'DONOR', status: 'ACTIVE', accessToken: 't' });
    const { unmount } = renderShell('/dashboard');
    expect(screen.getByText('Merci de donner')).toBeInTheDocument();
    unmount();

    renderShell('/profile');
    expect(screen.queryByText('Merci de donner')).not.toBeInTheDocument();
  });
});
