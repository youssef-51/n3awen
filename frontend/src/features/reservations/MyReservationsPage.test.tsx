import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { MemoryRouter } from 'react-router-dom';
import { http, HttpResponse } from 'msw';
import '../../shared/i18n/i18n';
import MyReservationsPage from './MyReservationsPage';
import { server } from '../../mocks/server';

function renderPage() {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  render(
    <MemoryRouter>
      <QueryClientProvider client={client}>
        <MyReservationsPage />
      </QueryClientProvider>
    </MemoryRouter>,
  );
}

describe('MyReservationsPage', () => {
  it('liste les collectes avec statut, donateur, poids et date', async () => {
    renderPage();

    expect(await screen.findByRole('heading', { name: 'Mes collectes' })).toBeInTheDocument();
    expect(await screen.findByRole('heading', { name: 'Légumes du marché' })).toBeInTheDocument();
    expect(screen.getByText('Récupérée')).toBeInTheDocument();
    expect(screen.getByText('Libérée')).toBeInTheDocument();
    expect(screen.getByText(/Donateur : Marché Guéliz/)).toBeInTheDocument();
    expect(screen.getByText(/Collecté le/)).toBeInTheDocument();
    expect(screen.getAllByText(/Réservé le/)).toHaveLength(2);
  });

  it('ne propose d’ouvrir la réservation que pour celle qui est encore active', async () => {
    renderPage();

    const link = await screen.findByRole('link', { name: 'Ouvrir la réservation' });
    expect(link).toHaveAttribute('href', '/reservations/00000000-0000-0000-0000-000000002001');
    expect(screen.getAllByRole('link')).toHaveLength(1);
  });

  it('affiche un message quand il n’y a encore rien', async () => {
    server.use(
      http.get('/api/me/reservations', () =>
        HttpResponse.json({ content: [], page: 0, size: 20, totalElements: 0, totalPages: 0 }),
      ),
    );
    renderPage();

    expect(await screen.findByText("Vous n'avez pas encore réservé de don.")).toBeInTheDocument();
  });

  it('pagine : la page suivante est demandée au serveur', async () => {
    const user = userEvent.setup();
    const requested: string[] = [];
    server.use(
      http.get('/api/me/reservations', ({ request }) => {
        const page = new URL(request.url).searchParams.get('page') ?? '0';
        requested.push(page);
        return HttpResponse.json({
          content: [
            {
              id: `00000000-0000-0000-0000-00000000000${page}`,
              donationId: '00000000-0000-0000-0000-000000001001',
              donationTitle: `Don de la page ${Number(page) + 1}`,
              donorName: 'Donateur',
              weightKg: 1,
              status: 'CANCELLED',
              reservedAt: new Date(Date.now() - 3600_000).toISOString(),
              expiresAt: new Date(Date.now() - 3000_000).toISOString(),
              collectedAt: null,
            },
          ],
          page: Number(page),
          size: 20,
          totalElements: 2,
          totalPages: 2,
        });
      }),
    );
    renderPage();

    expect(await screen.findByText('Page 1 sur 2')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Précédent' })).toBeDisabled();
    await user.click(screen.getByRole('button', { name: 'Suivant' }));

    expect(await screen.findByRole('heading', { name: 'Don de la page 2' })).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Suivant' })).toBeDisabled();
    expect(requested).toEqual(['0', '1']);
  });

  it('propose de réessayer quand le chargement échoue', async () => {
    server.use(http.get('/api/me/reservations', () => new HttpResponse(null, { status: 500 })));
    renderPage();

    expect(await screen.findByRole('alert')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Réessayer' })).toBeInTheDocument();
  });
});
