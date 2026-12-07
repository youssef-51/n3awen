import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { http, HttpResponse } from 'msw';
import '../../shared/i18n/i18n';
import ReservationPage from './ReservationPage';
import { server } from '../../mocks/server';

const RESERVATION_ID = '00000000-0000-0000-0000-000000002001';
const DONATION_ID = '00000000-0000-0000-0000-000000001001';

function renderPage(id: string, state?: { pickupCode: string | null }) {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  render(
    <MemoryRouter initialEntries={[{ pathname: `/reservations/${id}`, state }]}>
      <QueryClientProvider client={client}>
        <Routes>
          <Route path="/reservations/:id" element={<ReservationPage />} />
        </Routes>
      </QueryClientProvider>
    </MemoryRouter>,
  );
}

const reservation = (overrides: Record<string, unknown>) =>
  http.get('/api/reservations/:id', () =>
    HttpResponse.json({
      id: RESERVATION_ID,
      donationId: DONATION_ID,
      status: 'ACTIVE',
      reservedAt: new Date(Date.now() - 60_000).toISOString(),
      expiresAt: new Date(Date.now() + 600_000).toISOString(),
      ...overrides,
    }),
  );

describe('ReservationPage', () => {
  it('affiche le compte à rebours, le code reçu à la création et le donateur', async () => {
    renderPage(RESERVATION_ID, { pickupCode: '482915' });

    expect(await screen.findByRole('heading', { name: 'Ma réservation' })).toBeInTheDocument();
    expect(await screen.findByText('482915')).toBeInTheDocument();
    expect(screen.getByText(/^(9|10):\d\d$/)).toBeInTheDocument();
    expect(await screen.findByText('Couscous du restaurant')).toBeInTheDocument();
    expect(await screen.findByRole('link', { name: '+212600000001' })).toBeInTheDocument();
  });

  it('affiche le QR code de collecte, même en revenant sur la page sans le code', async () => {
    renderPage(RESERVATION_ID);

    expect(
      await screen.findByRole('img', { name: /QR code de collecte à faire scanner/ }),
    ).toBeInTheDocument();
  });

  it('n’affiche pas de QR code quand la réservation n’est plus active', async () => {
    server.use(reservation({ status: 'COLLECTED' }));
    renderPage(RESERVATION_ID);

    await screen.findByRole('status');
    expect(screen.queryByRole('img', { name: /QR code/ })).not.toBeInTheDocument();
  });

  it('explique que le QR est indisponible quand le serveur le refuse', async () => {
    server.use(
      http.get('/api/reservations/:id/qr', () =>
        HttpResponse.json(
          { status: 409, code: 'RESERVATION_NOT_ACTIVE', message: 'x' },
          { status: 409 },
        ),
      ),
    );
    renderPage(RESERVATION_ID);

    expect(await screen.findByText(/QR code indisponible/)).toBeInTheDocument();
  });

  it('explique que le code n’est plus affiché quand on revient sur la page', async () => {
    renderPage(RESERVATION_ID);

    expect(
      await screen.findByText(/affiché qu'une seule fois, au moment de la réservation/),
    ).toBeInTheDocument();
    expect(screen.queryByText('482915')).not.toBeInTheDocument();
  });

  it('indique que le délai est écoulé et masque le code', async () => {
    server.use(reservation({ expiresAt: new Date(Date.now() - 1000).toISOString() }));
    renderPage(RESERVATION_ID, { pickupCode: '482915' });

    expect(await screen.findByRole('status')).toHaveTextContent(
      'Le délai de réservation est écoulé.',
    );
    expect(screen.queryByText('482915')).not.toBeInTheDocument();
  });

  it('affiche le statut d’une réservation terminée', async () => {
    server.use(reservation({ status: 'COLLECTED' }));
    renderPage(RESERVATION_ID);

    expect(await screen.findByRole('status')).toHaveTextContent('Récupérée');
  });

  it('affiche « introuvable » pour une réservation inconnue', async () => {
    renderPage('00000000-0000-0000-0000-00000000dead');

    expect(await screen.findByRole('alert')).toHaveTextContent('Réservation introuvable');
  });

  it('affiche le compte à rebours en orange', async () => {
    renderPage(RESERVATION_ID, { pickupCode: '482915' });

    const timer = await screen.findByRole('timer');
    expect(timer).toHaveTextContent(/^(9|10):\d\d$/);
    expect(timer).toHaveClass('text-orange-700');
  });

  it('relit l’état dès que le délai est écoulé et affiche la libération', async () => {
    let calls = 0;
    server.use(
      http.get('/api/reservations/:id', () => {
        calls += 1;
        return HttpResponse.json({
          id: RESERVATION_ID,
          donationId: DONATION_ID,
          status: calls > 1 ? 'RELEASED' : 'ACTIVE',
          reservedAt: new Date(Date.now() - 60_000).toISOString(),
          expiresAt: new Date(Date.now() - 1000).toISOString(),
        });
      }),
    );
    renderPage(RESERVATION_ID, { pickupCode: '482915' });

    await waitFor(() => expect(screen.getByRole('status')).toHaveTextContent('Libérée'));
    expect(calls).toBeGreaterThanOrEqual(2);
  });
});

describe('ReservationPage : annuler la réservation (US-20)', () => {
  it('demande confirmation puis annule : le don est de nouveau disponible', async () => {
    renderPage(RESERVATION_ID);
    const user = userEvent.setup();

    await user.click(await screen.findByRole('button', { name: 'Annuler la réservation' }));
    expect(screen.getByText(/Annuler n'est pas une non-collecte/)).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Oui, annuler la réservation' }));

    expect(
      await screen.findByText('Réservation annulée : le don est de nouveau disponible.'),
    ).toBeInTheDocument();
    await waitFor(() => expect(screen.getByText('Annulée')).toBeInTheDocument());
    expect(
      screen.queryByRole('button', { name: 'Annuler la réservation' }),
    ).not.toBeInTheDocument();
  });

  it('ne fait rien quand on garde la réservation', async () => {
    let deleted = 0;
    server.use(
      http.delete('/api/reservations/:id', () => {
        deleted += 1;
        return new HttpResponse(null, { status: 204 });
      }),
    );
    renderPage(RESERVATION_ID);
    const user = userEvent.setup();

    await user.click(await screen.findByRole('button', { name: 'Annuler la réservation' }));
    await user.click(screen.getByRole('button', { name: 'Non, la garder' }));

    expect(screen.getByRole('button', { name: 'Annuler la réservation' })).toBeInTheDocument();
    expect(deleted).toBe(0);
  });

  it('ne propose plus d’annuler quand le délai est écoulé', async () => {
    server.use(reservation({ expiresAt: new Date(Date.now() - 1000).toISOString() }));
    renderPage(RESERVATION_ID);

    expect(await screen.findByText('Le délai de réservation est écoulé.')).toBeInTheDocument();
    expect(
      screen.queryByRole('button', { name: 'Annuler la réservation' }),
    ).not.toBeInTheDocument();
  });

  it('affiche l’erreur du serveur quand l’annulation est refusée', async () => {
    server.use(
      http.delete('/api/reservations/:id', () =>
        HttpResponse.json(
          { code: 'RESERVATION_EXPIRED', message: 'Délai écoulé', status: 409 },
          { status: 409 },
        ),
      ),
    );
    renderPage(RESERVATION_ID);
    const user = userEvent.setup();

    await user.click(await screen.findByRole('button', { name: 'Annuler la réservation' }));
    await user.click(screen.getByRole('button', { name: 'Oui, annuler la réservation' }));

    expect(await screen.findByRole('alert')).toHaveTextContent(
      'Le délai de réservation est écoulé.',
    );
    expect(screen.getByRole('button', { name: 'Annuler la réservation' })).toBeInTheDocument();
  });
});
