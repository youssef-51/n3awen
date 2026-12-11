import { render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { MemoryRouter } from 'react-router-dom';
import { http, HttpResponse } from 'msw';
import '../../shared/i18n/i18n';
import DashboardPage from './DashboardPage';
import { server } from '../../mocks/server';
import { useSession } from '../../shared/auth/session';

function renderPage(client = new QueryClient({ defaultOptions: { queries: { retry: false } } })) {
  render(
    <MemoryRouter initialEntries={['/dashboard']}>
      <QueryClientProvider client={client}>
        <DashboardPage />
      </QueryClientProvider>
    </MemoryRouter>,
  );
  return client;
}

function signInAs(role: 'DONOR' | 'ASSOCIATION' | 'ADMIN' | null) {
  useSession.setState({ role, accessToken: role ? 't' : null, refreshToken: null });
}

afterEach(() => signInAs(null));

describe('DashboardPage : donateur', () => {
  it('affiche kg, repas, CO2, dons et points avec la formule d’impact', async () => {
    signInAs('DONOR');
    renderPage();

    expect(await screen.findByRole('heading', { name: 'Mon impact' })).toBeInTheDocument();
    expect(screen.getByText('kg sauvés').previousSibling).toHaveTextContent('12');
    expect(screen.getByText('repas').previousSibling).toHaveTextContent('24');
    expect(screen.getByText('kg de CO2 évités').previousSibling).toHaveTextContent('30');
    expect(screen.getByText('dons collectés').previousSibling).toHaveTextContent('2');
    expect(screen.getByText('points').previousSibling).toHaveTextContent('120');
    expect(screen.queryByText('non-collectes ce mois')).not.toBeInTheDocument();
  });

  it('donne les kilos des 6 derniers mois dans un tableau lisible par un lecteur d’écran', async () => {
    signInAs('DONOR');
    renderPage();

    const table = await screen.findByRole('table', { name: 'Kilos sauvés par mois' });
    expect(within(table).getAllByRole('row')).toHaveLength(7); // en-tête + 6 mois
  });

  it('met les chiffres à jour quand une collecte invalide « my-stats » (scénario de démo)', async () => {
    signInAs('DONOR');
    const client = renderPage();
    await screen.findByText('kg sauvés');
    server.use(
      http.get('/api/me/stats', () =>
        HttpResponse.json({
          points: 170,
          totalKg: 17,
          donationsCount: 3,
          mealsEstimate: 34,
          co2SavedKg: 42.5,
          noShowCount: 0,
          badges: [],
          monthlyKg: [],
        }),
      ),
    );

    await client.invalidateQueries({ queryKey: ['my-stats'] });

    await waitFor(() =>
      expect(screen.getByText('kg sauvés').previousSibling).toHaveTextContent('17'),
    );
    expect(screen.getByText('repas').previousSibling).toHaveTextContent('34');
    expect(screen.getByText('kg de CO2 évités').previousSibling).toHaveTextContent('42,5');
  });

  it('dit qu’il n’y a pas encore de badge, puis liste ceux obtenus', async () => {
    signInAs('DONOR');
    renderPage();
    expect(await screen.findByText(/Pas encore de badge/)).toBeInTheDocument();
  });

  it('affiche les badges obtenus par leur nom', async () => {
    signInAs('DONOR');
    server.use(
      http.get('/api/me/stats', () =>
        HttpResponse.json({
          points: 1000,
          totalKg: 120,
          donationsCount: 30,
          mealsEstimate: 240,
          co2SavedKg: 300,
          noShowCount: 0,
          badges: ['HERO'],
          monthlyKg: [],
        }),
      ),
    );
    renderPage();

    expect(await screen.findByText('Héros Anti-Gaspillage')).toBeInTheDocument();
  });

  it('affiche un message si les statistiques ne se chargent pas', async () => {
    signInAs('DONOR');
    server.use(http.get('/api/me/stats', () => HttpResponse.json({}, { status: 500 })));
    renderPage();

    expect(await screen.findByRole('alert')).toHaveTextContent('Impossible de charger');
  });
});

describe('DashboardPage : association', () => {
  it('montre les collectes effectuées et le compteur de non-collectes', async () => {
    signInAs('ASSOCIATION');
    renderPage();

    expect(await screen.findByText('collectes effectuées')).toBeInTheDocument();
    expect(screen.getByText('non-collectes ce mois').previousSibling).toHaveTextContent('1/3');
    expect(screen.queryByRole('note')).not.toBeInTheDocument(); // 1/3 : pas d'avertissement
    expect(screen.queryByText('dons collectés')).not.toBeInTheDocument();
  });

  it('avertit à 2/3 que la prochaine non-collecte déclenchera la pénalité', async () => {
    signInAs('ASSOCIATION');
    server.use(
      http.get('/api/me/stats', () =>
        HttpResponse.json({
          points: 120,
          totalKg: 12,
          donationsCount: 2,
          mealsEstimate: 24,
          co2SavedKg: 30,
          noShowCount: 2,
          noShowLimit: 3,
          badges: [],
          monthlyKg: [],
        }),
      ),
    );
    renderPage();

    expect((await screen.findByText('non-collectes ce mois')).previousSibling).toHaveTextContent(
      '2/3',
    );
    expect(screen.getByRole('note')).toHaveTextContent('2 non-collectes sur 3');
  });
});

describe('DashboardPage : admin', () => {
  it('affiche impact, taux de collecte vs objectif, signalements et top donateurs', async () => {
    signInAs('ADMIN');
    renderPage();

    expect(
      await screen.findByRole('heading', { name: 'Statistiques de la plateforme' }),
    ).toBeInTheDocument();
    expect(await screen.findByText('taux de collecte')).toBeInTheDocument();
    expect(screen.getByText('taux de collecte').previousSibling).toHaveTextContent('80 %');
    expect(screen.getByText('Objectif de 70 % atteint')).toBeInTheDocument();
    expect(screen.getByText('délai réservation → collecte').previousSibling).toHaveTextContent(
      '22 min',
    );
    expect(screen.getByText('signalements ouverts').previousSibling).toHaveTextContent('1');
    expect(screen.getByRole('link', { name: /associations à valider/ })).toHaveAttribute(
      'href',
      '/admin/associations',
    );
    expect(screen.getByText(/Restaurant Al Baraka/)).toBeInTheDocument();
    expect(screen.getByText(/Boulangerie Atlas/)).toBeInTheDocument();
  });

  it('montre le diagramme de l’activité par quartier dans le dashboard admin', async () => {
    signInAs('ADMIN');
    renderPage();

    expect(await screen.findByText('Activité par quartier')).toBeInTheDocument();
    expect(await screen.findByRole('row', { name: /Autres quartiers/ })).toBeInTheDocument();
  });

  it('signale un taux sous l’objectif de 70 %', async () => {
    signInAs('ADMIN');
    server.use(
      http.get('/api/admin/stats', () =>
        HttpResponse.json({
          from: '2026-12-01',
          to: '2026-12-02',
          donationsCount: 4,
          collectedCount: 1,
          totalKg: 5,
          mealsEstimate: 10,
          co2SavedKg: 12.5,
          activeUsers: 3,
          collectionRate: 0.5,
          averageReservationToCollectMinutes: null,
          pendingAssociations: 0,
          openReports: 0,
          perDay: [],
          topDonors: [],
        }),
      ),
    );
    renderPage();

    expect(
      await screen.findByText('Sous l’objectif de 70 %'.replace('’', "'")),
    ).toBeInTheDocument();
    expect(screen.getByText('délai réservation → collecte').previousSibling).toHaveTextContent('—');
    expect(screen.getByText('Aucune collecte sur la période.')).toBeInTheDocument();
  });

  it('affiche « — » quand aucune réservation n’est terminée', async () => {
    signInAs('ADMIN');
    server.use(
      http.get('/api/admin/stats', () =>
        HttpResponse.json({
          from: '2026-12-01',
          to: '2026-12-02',
          donationsCount: 0,
          collectedCount: 0,
          totalKg: 0,
          mealsEstimate: 0,
          co2SavedKg: 0,
          activeUsers: 0,
          collectionRate: null,
          averageReservationToCollectMinutes: null,
          pendingAssociations: 0,
          openReports: 0,
          perDay: [],
          topDonors: [],
        }),
      ),
    );
    renderPage();

    expect(
      await screen.findByText('Aucune réservation terminée sur la période'),
    ).toBeInTheDocument();
  });

  it('relit les statistiques pour la période choisie et refuse une période inversée', async () => {
    signInAs('ADMIN');
    const requests: string[] = [];
    server.use(
      http.get('/api/admin/stats', ({ request }) => {
        requests.push(new URL(request.url).search);
        return HttpResponse.json({
          from: '2026-12-01',
          to: '2026-12-02',
          donationsCount: 1,
          collectedCount: 1,
          totalKg: 5,
          mealsEstimate: 10,
          co2SavedKg: 12.5,
          activeUsers: 1,
          collectionRate: 1,
          averageReservationToCollectMinutes: 5,
          pendingAssociations: 0,
          openReports: 0,
          perDay: [],
          topDonors: [],
        });
      }),
    );
    renderPage();
    await screen.findByText('taux de collecte');
    const user = userEvent.setup();

    const from = screen.getByLabelText('Du');
    await user.clear(from);
    await user.type(from, '2026-12-01');
    const to = screen.getByLabelText('Au');
    await user.clear(to);
    await user.type(to, '2026-12-03');

    await waitFor(() => expect(requests.at(-1)).toBe('?from=2026-12-01&to=2026-12-03'));
    await user.clear(from);
    await user.type(from, '2026-12-20');
    expect(
      await screen.findByText('La date de début doit précéder la date de fin.'),
    ).toBeInTheDocument();
    expect(requests.at(-1)).toBe('?from=2026-12-01&to=2026-12-03');
  });
});

describe('DashboardPage : accès', () => {
  it('renvoie vers la connexion quand personne n’est connecté', () => {
    signInAs(null);
    renderPage();

    expect(screen.queryByRole('heading')).not.toBeInTheDocument();
  });
});
