import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { http, HttpResponse } from 'msw';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import '../../shared/i18n/i18n';
import { server } from '../../mocks/server';
import { useSession } from '../../shared/auth/session';
import { LogoutButton } from './LogoutButton';

function renderButton(queryClient = new QueryClient()) {
  render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter initialEntries={['/profile']}>
        <LogoutButton />
        <Routes>
          <Route path="/profile" element={<p>page profil</p>} />
          <Route path="/login" element={<p>page connexion</p>} />
        </Routes>
      </MemoryRouter>
    </QueryClientProvider>,
  );
  return queryClient;
}

describe('LogoutButton', () => {
  beforeEach(() => {
    useSession.setState({ role: 'DONOR', accessToken: 'access' });
  });
  afterEach(() => useSession.getState().signOut());

  it('révoque le refresh token (cookie, sans corps), ferme la session, vide le cache et renvoie vers la connexion', async () => {
    let body: string | null = null;
    server.use(
      http.post('/api/auth/logout', async ({ request }) => {
        body = await request.text();
        return new HttpResponse(null, { status: 204 });
      }),
    );
    const queryClient = renderButton();
    queryClient.setQueryData(['profile'], { name: 'Ancien compte' });

    await userEvent.click(screen.getByRole('button', { name: 'Se déconnecter' }));

    expect(await screen.findByText('page connexion')).toBeInTheDocument();
    expect(body).toBe('');
    expect(useSession.getState()).toMatchObject({
      role: null,
      accessToken: null,
    });
    expect(queryClient.getQueryData(['profile'])).toBeUndefined();
  });

  it('se déconnecte quand même si le serveur est injoignable', async () => {
    server.use(http.post('/api/auth/logout', () => HttpResponse.error()));
    renderButton();

    await userEvent.click(screen.getByRole('button', { name: 'Se déconnecter' }));

    expect(await screen.findByText('page connexion')).toBeInTheDocument();
    expect(useSession.getState().role).toBeNull();
  });
});
