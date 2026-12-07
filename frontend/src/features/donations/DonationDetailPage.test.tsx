import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { http, HttpResponse } from 'msw';
import '../../shared/i18n/i18n';
import DonationDetailPage from './DonationDetailPage';
import ReservationPage from '../reservations/ReservationPage';
import { server } from '../../mocks/server';
import { useSession } from '../../shared/auth/session';

const AVAILABLE_ID = '00000000-0000-0000-0000-000000001002';
const RESERVED_BY_ME_ID = '00000000-0000-0000-0000-000000001001';

function renderPage(id: string) {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  render(
    <MemoryRouter initialEntries={[`/donations/${id}`]}>
      <QueryClientProvider client={client}>
        <Routes>
          <Route path="/donations/:id" element={<DonationDetailPage />} />
          <Route path="/reservations/:id" element={<ReservationPage />} />
        </Routes>
      </QueryClientProvider>
    </MemoryRouter>,
  );
}

function noShowsAre(noShowCount: number) {
  server.use(
    http.get('/api/me/stats', () =>
      HttpResponse.json({ points: 0, totalKg: 0, donationsCount: 0, noShowCount, noShowLimit: 3 }),
    ),
  );
}

describe('DonationDetailPage', () => {
  afterEach(() => useSession.getState().signOut());

  it('affiche le détail d’un don disponible, sans téléphone, avec un bouton Réserver', async () => {
    renderPage(AVAILABLE_ID);

    expect(await screen.findByRole('heading', { name: 'Pain du jour' })).toBeInTheDocument();
    expect(screen.getByText('Disponible')).toBeInTheDocument();
    expect(screen.getByText('à 2.8 km')).toBeInTheDocument();
    expect(screen.getByText('Boulangerie Guéliz')).toBeInTheDocument();
    expect(screen.getByText('Gluten')).toBeInTheDocument();
    expect(screen.getByText('Au chaud')).toBeInTheDocument();
    expect(screen.getByText(/visible après la réservation/)).toBeInTheDocument();
    expect(screen.queryByRole('link', { name: /\+212/ })).not.toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Réserver' })).toBeInTheDocument();
  });

  it('avertit avant la réservation quand la prochaine non-collecte déclencherait la pénalité (2/3)', async () => {
    useSession
      .getState()
      .signIn({ accessToken: 't', refreshToken: 'r', role: 'ASSOCIATION' } as never);
    noShowsAre(2);
    renderPage(AVAILABLE_ID);

    expect(await screen.findByRole('note')).toHaveTextContent('2 non-collectes sur 3');
    expect(screen.getByRole('button', { name: 'Réserver' })).toBeEnabled(); // averti, pas empêché
  });

  it('n’avertit pas en dessous de 2/3', async () => {
    useSession
      .getState()
      .signIn({ accessToken: 't', refreshToken: 'r', role: 'ASSOCIATION' } as never);
    noShowsAre(1);
    renderPage(AVAILABLE_ID);

    await screen.findByRole('button', { name: 'Réserver' });
    expect(screen.queryByRole('note')).not.toBeInTheDocument();
  });

  it('montre le téléphone du donateur seulement à l’association qui a réservé', async () => {
    renderPage(RESERVED_BY_ME_ID);

    expect(await screen.findByText('Vous avez réservé ce don.')).toBeInTheDocument();
    expect(screen.getByRole('link', { name: '+212600000001' })).toHaveAttribute(
      'href',
      'tel:+212600000001',
    );
    expect(screen.queryByRole('button', { name: 'Réserver' })).not.toBeInTheDocument();
  });

  it('indique qu’un don réservé par une autre association n’est plus disponible', async () => {
    server.use(
      http.get('/api/donations/:id', () =>
        HttpResponse.json({
          id: AVAILABLE_ID,
          title: 'Pain du jour',
          type: 'PAIN',
          quantity: 40,
          weightKg: 8,
          expireAt: new Date(Date.now() + 3600_000).toISOString(),
          status: 'RESERVED',
          createdAt: new Date().toISOString(),
          latitude: 31.63,
          longitude: -8,
          distanceKm: 2.8,
          donorName: 'Boulangerie Guéliz',
          allergens: [],
          reservedByMe: false,
        }),
      ),
    );
    renderPage(AVAILABLE_ID);

    expect(await screen.findByText("Ce don n'est plus disponible.")).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Réserver' })).not.toBeInTheDocument();
    expect(screen.getByText('Aucun allergène déclaré')).toBeInTheDocument();
  });

  it('affiche la conservation et les allergènes traduits, et garde un code inconnu tel quel', async () => {
    server.use(
      http.get('/api/donations/:id', () =>
        HttpResponse.json({
          id: AVAILABLE_ID,
          title: 'Couscous',
          type: 'PLAT',
          quantity: 10,
          weightKg: 8,
          expireAt: new Date(Date.now() + 3600_000).toISOString(),
          status: 'AVAILABLE',
          createdAt: new Date().toISOString(),
          storage: 'FROID',
          latitude: 31.63,
          longitude: -8,
          distanceKm: 2.8,
          donorName: 'Boulangerie Guéliz',
          allergens: ['GLUTEN', 'FRUITS_A_COQUE', 'KIWI'],
          reservedByMe: false,
        }),
      ),
    );
    renderPage(AVAILABLE_ID);

    expect(await screen.findByText('Au frais')).toBeInTheDocument();
    expect(screen.getByText('Gluten')).toBeInTheDocument();
    expect(screen.getByText('Fruits à coque')).toBeInTheDocument();
    expect(screen.getByText('KIWI')).toBeInTheDocument();
  });

  it('affiche « introuvable » quand l’API répond 404', async () => {
    renderPage('00000000-0000-0000-0000-00000000dead');

    expect(await screen.findByRole('alert')).toHaveTextContent('Don introuvable');
    expect(screen.getByRole('link', { name: 'Retour à la carte' })).toHaveAttribute(
      'href',
      '/donations',
    );
  });

  it('invite à faire vérifier l’association quand l’API répond 403', async () => {
    server.use(
      http.get('/api/donations/:id', () =>
        HttpResponse.json({ status: 403, code: 'ACCOUNT_NOT_ACTIVE' }, { status: 403 }),
      ),
    );
    renderPage(AVAILABLE_ID);

    expect(await screen.findByRole('alert')).toHaveTextContent('doit être vérifiée');
    expect(screen.getByRole('link', { name: /état de mon dossier/ })).toHaveAttribute(
      'href',
      '/association/verification',
    );
  });

  it('réserve le don puis ouvre « Ma réservation » avec le code et le compte à rebours', async () => {
    renderPage(AVAILABLE_ID);

    await userEvent.click(await screen.findByRole('button', { name: 'Réserver' }));

    expect(await screen.findByRole('heading', { name: 'Ma réservation' })).toBeInTheDocument();
    expect(screen.getByText('482915')).toBeInTheDocument();
    expect(screen.getByText(/^1[45]:\d\d$/)).toBeInTheDocument();
    expect(await screen.findByRole('link', { name: '+212600000001' })).toBeInTheDocument();
  });

  it('affiche un message clair quand une autre association a réservé en premier (409)', async () => {
    server.use(
      http.post('/api/donations/:id/reservations', () =>
        HttpResponse.json(
          { status: 409, code: 'DONATION_NOT_AVAILABLE', message: 'x', path: '/', timestamp: '' },
          { status: 409 },
        ),
      ),
    );
    renderPage(AVAILABLE_ID);

    await userEvent.click(await screen.findByRole('button', { name: 'Réserver' }));

    expect(await screen.findByRole('alert')).toHaveTextContent("vient d'être réservé");
    expect(screen.queryByRole('heading', { name: 'Ma réservation' })).not.toBeInTheDocument();
  });

  it('indique la fin du blocage quand l’association est bloquée (403 ASSOCIATION_BLOCKED)', async () => {
    server.use(
      http.post('/api/donations/:id/reservations', () =>
        HttpResponse.json(
          {
            status: 403,
            code: 'ASSOCIATION_BLOCKED',
            message: 'x',
            path: '/',
            timestamp: '',
            details: { blockedUntil: '2026-12-06T10:00:00Z' },
          },
          { status: 403 },
        ),
      ),
    );
    renderPage(AVAILABLE_ID);

    await userEvent.click(await screen.findByRole('button', { name: 'Réserver' }));

    const alert = await screen.findByRole('alert');
    expect(alert).toHaveTextContent("bloquées jusqu'au");
    expect(alert).toHaveTextContent('2026');
  });

  it('réutilise la même Idempotency-Key à chaque essai sur la même page', async () => {
    const keys: (string | null)[] = [];
    server.use(
      http.post('/api/donations/:id/reservations', ({ request }) => {
        keys.push(request.headers.get('Idempotency-Key'));
        return HttpResponse.json(
          {
            status: 409,
            code: 'TOO_MANY_ACTIVE_RESERVATIONS',
            message: 'x',
            path: '/',
            timestamp: '',
          },
          { status: 409 },
        );
      }),
    );
    renderPage(AVAILABLE_ID);

    const button = await screen.findByRole('button', { name: 'Réserver' });
    await userEvent.click(button);
    await screen.findByRole('alert');
    await userEvent.click(button);
    await screen.findByRole('alert');

    expect(keys).toHaveLength(2);
    expect(keys[0]).toMatch(/^[0-9a-f-]{36}$/);
    expect(keys[1]).toBe(keys[0]);
  });
});
