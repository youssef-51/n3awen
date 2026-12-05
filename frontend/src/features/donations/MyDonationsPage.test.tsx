import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { MemoryRouter } from 'react-router-dom';
import { http, HttpResponse } from 'msw';
import '../../shared/i18n/i18n';
import MyDonationsPage from './MyDonationsPage';
import { server } from '../../mocks/server';

function renderPage() {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  render(
    <MemoryRouter>
      <QueryClientProvider client={client}>
        <MyDonationsPage />
      </QueryClientProvider>
    </MemoryRouter>,
  );
}

async function typeCode(code: string) {
  const user = userEvent.setup();
  const input = await screen.findByLabelText('Code de collecte (6 chiffres)');
  await user.type(input, code);
  await user.click(screen.getByRole('button', { name: 'Confirmer la collecte' }));
}

describe('MyDonationsPage', () => {
  it('liste les dons et propose le code seulement pour le don réservé', async () => {
    renderPage();

    expect(
      await screen.findByRole('heading', { name: 'Couscous du restaurant' }),
    ).toBeInTheDocument();
    expect(screen.getByRole('heading', { name: 'Pain du jour' })).toBeInTheDocument();
    expect(screen.getByText('Réservé')).toBeInTheDocument();
    expect(screen.getByText(/Réservé par Association Al Amal/)).toBeInTheDocument();
    expect(screen.getAllByLabelText('Code de collecte (6 chiffres)')).toHaveLength(1);
  });

  it('refuse les caractères non numériques et garde le bouton désactivé tant qu’il manque des chiffres', async () => {
    renderPage();
    const user = userEvent.setup();
    const input = await screen.findByLabelText('Code de collecte (6 chiffres)');

    await user.type(input, '48a29');

    expect(input).toHaveValue('4829');
    expect(screen.getByRole('button', { name: 'Confirmer la collecte' })).toBeDisabled();
  });

  it('confirme la collecte avec le bon code et affiche le poids sauvé', async () => {
    renderPage();

    await typeCode('482915');

    expect(await screen.findByRole('status')).toHaveTextContent('Collecte confirmée : 10 kg');
    await waitFor(() => expect(screen.getByText('Récupéré')).toBeInTheDocument());
    expect(screen.queryByLabelText('Code de collecte (6 chiffres)')).not.toBeInTheDocument();
  });

  it('dit combien d’essais restent après un code faux', async () => {
    renderPage();

    await typeCode('000000');

    expect(await screen.findByText('Code incorrect. Il vous reste 4 essais.')).toBeInTheDocument();
  });

  it('bloque la saisie après 5 codes faux de suite', async () => {
    renderPage();

    for (let i = 0; i < 5; i += 1) {
      await typeCode('000000');
      await screen.findByText(/Code incorrect|Trop de codes faux/);
    }

    expect(
      await screen.findByText(/Trop de codes faux. Réessayez dans 5:0\d\./),
    ).toBeInTheDocument();
    expect(screen.getByLabelText('Code de collecte (6 chiffres)')).toBeDisabled();
    expect(screen.getByRole('button', { name: 'Confirmer la collecte' })).toBeDisabled();
  });

  it('affiche le blocage renvoyé par le serveur (429)', async () => {
    server.use(
      http.post('/api/reservations/:id/collect', () =>
        HttpResponse.json(
          {
            status: 429,
            code: 'PICKUP_CODE_LOCKED',
            message: 'x',
            details: { lockedUntil: new Date(Date.now() + 120_000).toISOString() },
          },
          { status: 429 },
        ),
      ),
    );
    renderPage();

    await typeCode('482915');

    expect(await screen.findByText(/Réessayez dans 2:00|Réessayez dans 1:5\d/)).toBeInTheDocument();
  });

  it('explique qu’une réservation expirée ne peut plus être collectée', async () => {
    server.use(
      http.post('/api/reservations/:id/collect', () =>
        HttpResponse.json(
          { status: 409, code: 'RESERVATION_EXPIRED', message: 'x' },
          { status: 409 },
        ),
      ),
    );
    renderPage();

    await typeCode('482915');

    expect(await screen.findByText('Le délai de réservation est écoulé.')).toBeInTheDocument();
  });

  it('indique quand la réservation est échue sans formulaire', async () => {
    server.use(
      http.get('/api/me/donations', () =>
        HttpResponse.json({
          content: [
            {
              id: 'd1',
              title: 'Tajine',
              type: 'PLAT',
              quantity: 3,
              weightKg: 2,
              expireAt: new Date(Date.now() + 3600_000).toISOString(),
              status: 'RESERVED',
              createdAt: new Date().toISOString(),
              reservationId: 'r1',
              reservationExpiresAt: new Date(Date.now() - 1000).toISOString(),
              associationName: 'Association Nour',
            },
          ],
          page: 0,
          size: 20,
          totalElements: 1,
          totalPages: 1,
        }),
      ),
    );
    renderPage();

    expect(
      await screen.findByText(/Le délai de réservation est écoulé : le don va redevenir/),
    ).toBeInTheDocument();
    expect(screen.queryByLabelText('Code de collecte (6 chiffres)')).not.toBeInTheDocument();
  });

  it('affiche un message quand il n’y a aucun don', async () => {
    server.use(
      http.get('/api/me/donations', () =>
        HttpResponse.json({ content: [], page: 0, size: 20, totalElements: 0, totalPages: 0 }),
      ),
    );
    renderPage();

    expect(await screen.findByText("Vous n'avez pas encore posté de don.")).toBeInTheDocument();
  });

  it('affiche le compte à rebours de la réservation, en orange, avec le formulaire de code', async () => {
    renderPage();

    const timer = await screen.findByRole('timer');
    expect(timer).toHaveTextContent(/^(9|10):\d\d$/);
    expect(timer).toHaveClass('text-orange-700');
    expect(screen.getAllByRole('timer')).toHaveLength(1);
  });

  it('relit l’état dès que le délai est écoulé et affiche le don de nouveau disponible', async () => {
    let calls = 0;
    server.use(
      http.get('/api/me/donations', () => {
        calls += 1;
        const released = calls > 1;
        return HttpResponse.json({
          content: [
            {
              id: '00000000-0000-0000-0000-000000001001',
              title: 'Couscous du restaurant',
              type: 'PLAT',
              quantity: 20,
              weightKg: 10,
              expireAt: new Date(Date.now() + 1_800_000).toISOString(),
              status: released ? 'AVAILABLE' : 'RESERVED',
              createdAt: new Date().toISOString(),
              ...(released
                ? {}
                : {
                    reservationId: '00000000-0000-0000-0000-000000002001',
                    reservationExpiresAt: new Date(Date.now() - 1000).toISOString(),
                    associationName: 'Association Al Amal',
                  }),
            },
          ],
          page: 0,
          size: 20,
          totalElements: 1,
          totalPages: 1,
        });
      }),
    );
    renderPage();

    expect(await screen.findByText('Disponible')).toBeInTheDocument();
    expect(calls).toBeGreaterThanOrEqual(2);
    expect(screen.queryByRole('timer')).not.toBeInTheDocument();
  });
});
