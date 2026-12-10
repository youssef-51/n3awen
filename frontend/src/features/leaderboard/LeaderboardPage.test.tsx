import { render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { MemoryRouter } from 'react-router-dom';
import { http, HttpResponse } from 'msw';
import '../../shared/i18n/i18n';
import LeaderboardPage from './LeaderboardPage';
import { server } from '../../mocks/server';
import { useSession } from '../../shared/auth/session';

function renderPage() {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  render(
    <MemoryRouter initialEntries={['/leaderboard']}>
      <QueryClientProvider client={client}>
        <LeaderboardPage />
      </QueryClientProvider>
    </MemoryRouter>,
  );
}

function signInAs(role: 'DONOR' | 'ASSOCIATION' | 'ADMIN' | null) {
  useSession.setState({ role, accessToken: role ? 't' : null, refreshToken: null });
}

afterEach(() => signInAs(null));

describe('LeaderboardPage', () => {
  it('affiche le classement global du mois, trié, et repère sa propre ligne', async () => {
    signInAs('DONOR');
    renderPage();

    expect(await screen.findByRole('heading', { name: 'Classement du mois' })).toBeInTheDocument();
    const rows = await screen.findAllByRole('listitem');
    expect(rows).toHaveLength(5);
    expect(within(rows[0]).getByText('Boulangerie Guéliz')).toBeInTheDocument();
    expect(within(rows[0]).getByText('120 points')).toBeInTheDocument();
    expect(within(rows[1]).getByText(/Association · Massira/)).toBeInTheDocument();
    // Ma ligne : repérée et marquée « vous », une seule fois
    expect(within(rows[3]).getByText('Restaurant Al Baraka')).toBeInTheDocument();
    expect(within(rows[3]).getByText('(vous)')).toBeInTheDocument();
    expect(rows[3]).toHaveAttribute('aria-current', 'true');
    expect(screen.getAllByText('(vous)')).toHaveLength(1);
    expect(screen.queryByText('Votre position')).not.toBeInTheDocument();
  });

  it('filtre par quartier', async () => {
    signInAs('ASSOCIATION');
    renderPage();
    await screen.findByText('Association Al Amal');

    await userEvent.selectOptions(screen.getByLabelText('Quartier'), 'Guéliz');

    await waitFor(() => expect(screen.queryByText('Association Al Amal')).not.toBeInTheDocument());
    expect(screen.getByText('Boulangerie Guéliz')).toBeInTheDocument();
    expect(screen.getByText('Restaurant Al Baraka')).toBeInTheDocument();
    expect(screen.queryByText('Restaurant Médina')).not.toBeInTheDocument();
  });

  it('propose tous les quartiers de la liste, pas seulement les 5 pilotes', async () => {
    signInAs('DONOR');
    renderPage();
    await screen.findByText('Association Al Amal');

    const options = within(screen.getByLabelText('Quartier'))
      .getAllByRole('option')
      .map((o) => o.textContent);
    expect(options).toHaveLength(20); // « Tous les quartiers » + 19 quartiers
    expect(options.slice(0, 6)).toEqual([
      'Tous les quartiers',
      'Guéliz',
      'Médina',
      'Daoudiate',
      'Massira',
      'Sidi Youssef Ben Ali',
    ]);
    expect(options).toContain('Agdal');
    expect(options).toContain('Hivernage');
  });

  it('affiche le classement d’un quartier hors pilotes', async () => {
    signInAs('DONOR');
    renderPage();
    await screen.findByText('Association Al Amal');

    await userEvent.selectOptions(screen.getByLabelText('Quartier'), 'Agdal');

    // Le faux serveur accepte le quartier (pas d'erreur) et n'a personne dedans
    expect(
      await screen.findByText("Personne n'a encore de points ce mois-ci."),
    ).toBeInTheDocument();
    expect(screen.queryByRole('alert')).not.toBeInTheDocument();
  });

  it('navigue entre les mois sans dépasser le mois en cours', async () => {
    signInAs('DONOR');
    renderPage();
    await screen.findByText('Association Al Amal');
    const next = screen.getByRole('button', { name: 'Mois suivant' });
    expect(next).toBeDisabled();

    await userEvent.click(screen.getByRole('button', { name: 'Mois précédent' }));

    // Le mois précédent n'a qu'un seul classé, et ce n'est pas moi
    await waitFor(() => expect(screen.queryByText('Association Al Amal')).not.toBeInTheDocument());
    expect(screen.getByText('200 points')).toBeInTheDocument();
    expect(screen.getByText(/pas encore de points ce mois-ci/)).toBeInTheDocument();
    expect(next).toBeEnabled();

    await userEvent.click(next);
    expect(await screen.findByText('Association Al Amal')).toBeInTheDocument();
    expect(next).toBeDisabled();
  });

  it('montre « Votre position » quand on est classé hors du top 10', async () => {
    signInAs('DONOR');
    server.use(
      http.get('/api/leaderboard', () =>
        HttpResponse.json({
          scope: 'global',
          month: '2026-12',
          entries: [
            {
              rank: 1,
              name: 'Champion',
              quartier: 'Médina',
              type: 'DONOR',
              points: 500,
              me: false,
            },
          ],
          me: { rank: 14, name: 'Moi', quartier: 'Guéliz', type: 'DONOR', points: 12, me: true },
          quartiers: ['Guéliz'],
        }),
      ),
    );
    renderPage();

    expect(await screen.findByText('Votre position')).toBeInTheDocument();
    expect(screen.getByText('Moi')).toBeInTheDocument();
    expect(screen.getByText('14')).toBeInTheDocument();
    expect(screen.getByText('12 points')).toBeInTheDocument();
  });

  it('explique qu’il n’y a personne quand le classement est vide', async () => {
    signInAs('DONOR');
    server.use(
      http.get('/api/leaderboard', () =>
        HttpResponse.json({
          scope: 'global',
          month: '2026-12',
          entries: [],
          me: null,
          quartiers: [],
        }),
      ),
    );
    renderPage();

    expect(
      await screen.findByText("Personne n'a encore de points ce mois-ci."),
    ).toBeInTheDocument();
  });

  it('affiche une erreur si le chargement échoue', async () => {
    signInAs('DONOR');
    server.use(http.get('/api/leaderboard', () => new HttpResponse(null, { status: 500 })));
    renderPage();

    expect(await screen.findByRole('alert')).toHaveTextContent(
      'Impossible de charger le classement.',
    );
  });

  it('renvoie un visiteur non connecté vers la connexion', () => {
    signInAs(null);
    renderPage();

    expect(screen.queryByRole('heading', { name: 'Classement du mois' })).not.toBeInTheDocument();
  });
});
