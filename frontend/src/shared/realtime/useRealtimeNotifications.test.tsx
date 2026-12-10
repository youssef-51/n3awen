import { act, render, screen } from '@testing-library/react';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { MemoryRouter } from 'react-router-dom';
import { http, HttpResponse } from 'msw';
import { vi } from 'vitest';
import '../i18n/i18n';
import { server } from '../../mocks/server';
import { useSession } from '../auth/session';
import RealtimeNotifications from './RealtimeNotifications';
import Toasts from './Toasts';
import { useToasts } from './toastStore';

interface FakeClient {
  config: {
    brokerURL: string;
    heartbeatIncoming: number;
    heartbeatOutgoing: number;
    beforeConnect: () => void;
    onConnect: () => void;
  };
  connectHeaders: Record<string, string>;
  subscriptions: Map<string, (message: { body: string }) => void>;
  activated: boolean;
  deactivated: boolean;
}

const { clients } = vi.hoisted(() => ({ clients: [] as FakeClient[] }));

vi.mock('@stomp/stompjs', () => ({
  Client: class implements Partial<FakeClient> {
    config: FakeClient['config'];
    connectHeaders: Record<string, string> = {};
    subscriptions: FakeClient['subscriptions'] = new Map();
    activated = false;
    deactivated = false;
    constructor(config: FakeClient['config']) {
      this.config = config;
      clients.push(this as unknown as FakeClient);
    }
    activate() {
      this.activated = true;
    }
    deactivate() {
      this.deactivated = true;
      return Promise.resolve();
    }
    subscribe(destination: string, callback: (message: { body: string }) => void) {
      this.subscriptions.set(destination, callback);
      return { unsubscribe: () => this.subscriptions.delete(destination) };
    }
  },
}));

const DONATION_ID = '00000000-0000-0000-0000-000000001001';

function renderRealtime() {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  const invalidate = vi.spyOn(queryClient, 'invalidateQueries');
  const view = render(
    <MemoryRouter>
      <QueryClientProvider client={queryClient}>
        <RealtimeNotifications />
        <Toasts />
      </QueryClientProvider>
    </MemoryRouter>,
  );
  return { ...view, invalidate };
}

function signInAs(role: 'ASSOCIATION' | 'DONOR', token = 'jwt-1') {
  useSession.getState().signIn({ accessToken: token, refreshToken: 'r', role } as never);
}

/** Simule la connexion établie : le serveur accepte le CONNECT et le client s'abonne. */
async function connectClient() {
  const client = clients[0];
  client.config.beforeConnect();
  await act(async () => {
    client.config.onConnect();
  });
  return client;
}

const push = (overrides: Record<string, unknown> = {}) => ({
  body: JSON.stringify({
    id: '00000000-0000-0000-0000-000000009001',
    type: 'donation.created',
    donationId: DONATION_ID,
    donationTitle: 'Couscous du restaurant',
    distanceM: 800,
    donationCreatedAt: new Date().toISOString(),
    ...overrides,
  }),
});

describe('temps réel des associations et des donateurs', () => {
  beforeEach(() => {
    clients.length = 0;
    window.localStorage.clear();
    useToasts.getState().clear();
    useSession.getState().signOut();
    // Rien à rattraper par défaut : chaque test choisit ce que le rattrapage trouve.
    server.use(
      http.get('/api/notifications', () =>
        HttpResponse.json({ content: [], page: 0, size: 20, totalElements: 0, totalPages: 0 }),
      ),
    );
  });

  it('ne se connecte pas sans session', () => {
    renderRealtime();

    expect(clients).toHaveLength(0);
  });

  it('se connecte aussi pour un donateur, mais sans suivre la carte des dons', async () => {
    renderRealtime();

    act(() => signInAs('DONOR'));
    expect(clients).toHaveLength(1);
    const client = await connectClient();

    expect(client.subscriptions.has('/user/queue/notifications')).toBe(true);
    expect(client.subscriptions.has('/topic/donations')).toBe(false);
  });

  it('prévient le donateur que son don est réservé et relit « Mes dons »', async () => {
    signInAs('DONOR');
    const { invalidate } = renderRealtime();
    const client = await connectClient();

    act(() =>
      client.subscriptions.get('/user/queue/notifications')!(
        push({ type: 'donation.reserved', distanceM: null, message: 'x' }),
      ),
    );

    expect(
      await screen.findByText(
        'Votre don « Couscous du restaurant » a été réservé par une association.',
      ),
    ).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Voir mes dons' })).toHaveAttribute(
      'href',
      '/me/donations',
    );
    expect(invalidate).toHaveBeenCalledWith({ queryKey: ['my-donations'] });
    expect(invalidate).toHaveBeenCalledWith({ queryKey: ['my-stats'] });
    expect(invalidate).toHaveBeenCalledWith({ queryKey: ['notifications'] });
  });

  it('annonce la collecte au donateur avec le poids et les points', async () => {
    signInAs('DONOR');
    renderRealtime();
    const client = await connectClient();

    act(() =>
      client.subscriptions.get('/user/queue/notifications')!(
        push({ type: 'donation.collected', distanceM: null, weightKg: 10, points: 15 }),
      ),
    );

    expect(
      await screen.findByText(
        'Collecte confirmée : « Couscous du restaurant », 10 kg sauvés. +15 points',
      ),
    ).toBeInTheDocument();
  });

  it('prévient l’association quand sa réservation expire, sans toucher aux dons manqués', async () => {
    signInAs('ASSOCIATION');
    const { invalidate } = renderRealtime();
    const client = await connectClient();
    invalidate.mockClear();

    act(() =>
      client.subscriptions.get('/user/queue/notifications')!(
        push({ type: 'donation.released', distanceM: null }),
      ),
    );

    expect(
      await screen.findByText(
        'Votre réservation de « Couscous du restaurant » a expiré sans collecte.',
      ),
    ).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Voir la carte des dons' })).toHaveAttribute(
      'href',
      '/donations',
    );
    expect(invalidate).toHaveBeenCalledWith({ queryKey: ['donations'] });
    expect(window.localStorage.length).toBe(1); // seule la date de dernière visite écrite à la connexion
  });

  it('prévient l’association que le donateur a annulé sa réservation, et pas le don', async () => {
    signInAs('ASSOCIATION');
    const { invalidate } = renderRealtime();
    const client = await connectClient();
    invalidate.mockClear();

    act(() =>
      client.subscriptions.get('/user/queue/notifications')!(
        push({ type: 'reservation.cancelled', distanceM: null }),
      ),
    );

    expect(
      await screen.findByText(
        'Le donateur a annulé votre réservation de « Couscous du restaurant » : le don est de nouveau disponible.',
      ),
    ).toBeInTheDocument();
    expect(invalidate).toHaveBeenCalledWith({ queryKey: ['reservation'] });
  });

  it('prévient l’association que ses réservations sont bloquées et relit son profil', async () => {
    signInAs('ASSOCIATION');
    const { invalidate } = renderRealtime();
    const client = await connectClient();
    invalidate.mockClear();
    const until = new Date(Date.now() + 24 * 3600_000).toISOString();

    act(() =>
      client.subscriptions.get('/user/queue/notifications')!(
        push({
          type: 'association.blocked',
          donationId: null,
          donationTitle: null,
          distanceM: null,
          expireAt: until,
        }),
      ),
    );

    expect(await screen.findByText(/Vos réservations sont bloquées jusqu'au/)).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Voir la carte des dons' })).toHaveAttribute(
      'href',
      '/donations',
    );
    expect(invalidate).toHaveBeenCalledWith({ queryKey: ['profile'] });
  });

  it('demande au donateur de confirmer la réclamation « j’étais sur place »', async () => {
    signInAs('DONOR');
    const { invalidate } = renderRealtime();
    const client = await connectClient();

    act(() =>
      client.subscriptions.get('/user/queue/notifications')!(
        push({
          type: 'reservation.disputed',
          donationId: null,
          donationTitle: null,
          distanceM: null,
        }),
      ),
    );

    expect(
      await screen.findByText(
        'Une association dit être venue chercher votre don : confirmez-vous ?',
      ),
    ).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Voir mes dons' })).toHaveAttribute(
      'href',
      '/me/donations',
    );
    expect(invalidate).toHaveBeenCalledWith({ queryKey: ['my-donations'] });
  });

  it('prévient l’association que sa réclamation a été tranchée', async () => {
    signInAs('ASSOCIATION');
    const { invalidate } = renderRealtime();
    const client = await connectClient();

    act(() =>
      client.subscriptions.get('/user/queue/notifications')!(
        push({
          type: 'reservation.dispute_resolved',
          donationId: null,
          donationTitle: null,
          distanceM: null,
        }),
      ),
    );

    expect(
      await screen.findByText("Une réclamation « j'étais sur place » a été tranchée."),
    ).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Voir mes collectes' })).toHaveAttribute(
      'href',
      '/me/reservations',
    );
    expect(invalidate).toHaveBeenCalledWith({ queryKey: ['my-reservations'] });
  });

  it('prévient le donateur que son don a été masqué', async () => {
    signInAs('DONOR');
    renderRealtime();
    const client = await connectClient();

    act(() =>
      client.subscriptions.get('/user/queue/notifications')!(
        push({ type: 'donation.hidden', distanceM: null }),
      ),
    );

    expect(
      await screen.findByText(
        'Votre don « Couscous du restaurant » a été masqué à la suite de signalements.',
      ),
    ).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Voir mes dons' })).toHaveAttribute(
      'href',
      '/me/donations',
    );
  });

  it('prévient celui qui a signalé de la décision de l’admin', async () => {
    signInAs('ASSOCIATION');
    renderRealtime();
    const client = await connectClient();

    act(() =>
      client.subscriptions.get('/user/queue/notifications')!(
        push({ type: 'report.accepted', donationId: null, distanceM: null }),
      ),
    );

    expect(
      await screen.findByText(
        'Merci : votre signalement concernant « Couscous du restaurant » a été retenu.',
      ),
    ).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Voir la carte des dons' })).toHaveAttribute(
      'href',
      '/donations',
    );
  });

  it('félicite l’utilisateur qui vient de gagner un badge', async () => {
    signInAs('DONOR');
    renderRealtime();
    const client = await connectClient();

    act(() =>
      client.subscriptions.get('/user/queue/notifications')!(
        push({ type: 'badge.hero', donationId: null, donationTitle: null, distanceM: null }),
      ),
    );

    expect(
      await screen.findByText('Bravo ! Vous avez débloqué le badge « Héros Anti-Gaspillage ».'),
    ).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Voir mon profil' })).toHaveAttribute(
      'href',
      '/profile',
    );
  });

  it('garde le texte du serveur pour un badge inconnu de l’écran', async () => {
    signInAs('ASSOCIATION');
    renderRealtime();
    const client = await connectClient();

    act(() =>
      client.subscriptions.get('/user/queue/notifications')!(
        push({
          type: 'badge.titan',
          message: 'Bravo ! Vous avez débloqué le badge « Titan ».',
          donationId: null,
          donationTitle: null,
          distanceM: null,
        }),
      ),
    );

    expect(
      await screen.findByText('Bravo ! Vous avez débloqué le badge « Titan ».'),
    ).toBeInTheDocument();
  });

  it('prévient le donateur que l’association a annulé sa réservation', async () => {
    signInAs('DONOR');
    renderRealtime();
    const client = await connectClient();

    act(() =>
      client.subscriptions.get('/user/queue/notifications')!(
        push({ type: 'reservation.cancelled', distanceM: null }),
      ),
    );

    expect(
      await screen.findByText(
        "L'association a annulé sa réservation de « Couscous du restaurant » : votre don est de nouveau disponible.",
      ),
    ).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Voir mes dons' })).toHaveAttribute(
      'href',
      '/me/donations',
    );
  });

  it('retombe sur le texte du serveur quand le titre du don est inconnu', async () => {
    signInAs('DONOR');
    renderRealtime();
    const client = await connectClient();

    act(() =>
      client.subscriptions.get('/user/queue/notifications')!(
        push({
          type: 'donation.expired',
          donationTitle: null,
          distanceM: null,
          message: 'Votre don a expiré sans être collecté.',
        }),
      ),
    );

    expect(await screen.findByText('Votre don a expiré sans être collecté.')).toBeInTheDocument();
  });

  it('se connecte avec le jeton de session et un battement de cœur de 10 s', () => {
    signInAs('ASSOCIATION', 'jwt-abc');
    renderRealtime();

    const client = clients[0];
    expect(client.activated).toBe(true);
    expect(client.config.brokerURL).toMatch(/^wss?:\/\/.+\/ws$/);
    expect(client.config.heartbeatIncoming).toBe(10_000);
    expect(client.config.heartbeatOutgoing).toBe(10_000);
    client.config.beforeConnect();
    expect(client.connectHeaders.Authorization).toBe('Bearer jwt-abc');
  });

  it('reprend le jeton renouvelé à chaque reconnexion', () => {
    signInAs('ASSOCIATION', 'jwt-old');
    renderRealtime();
    useSession
      .getState()
      .signIn({ accessToken: 'jwt-new', refreshToken: 'r', role: 'ASSOCIATION' } as never);

    clients[0].config.beforeConnect();

    expect(clients[0].connectHeaders.Authorization).toBe('Bearer jwt-new');
  });

  it('affiche « Nouveau don à 800 m » avec un lien vers le don et rafraîchit les cartes', async () => {
    signInAs('ASSOCIATION');
    const { invalidate } = renderRealtime();
    const client = await connectClient();

    act(() => client.subscriptions.get('/user/queue/notifications')!(push()));

    expect(
      await screen.findByText('Nouveau don à 800 m : Couscous du restaurant'),
    ).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Voir le don' })).toHaveAttribute(
      'href',
      `/donations/${DONATION_ID}`,
    );
    expect(invalidate).toHaveBeenCalledWith({ queryKey: ['donations'] });
  });

  it('alerte l’association quand le rayon d’un don s’élargit jusqu’à elle (donation.widened)', async () => {
    signInAs('ASSOCIATION');
    const { invalidate } = renderRealtime();
    const client = await connectClient();

    act(() =>
      client.subscriptions.get('/user/queue/notifications')!(
        push({ type: 'donation.widened', distanceM: 6200 }),
      ),
    );

    expect(
      await screen.findByText('Nouveau don à 6,2 km : Couscous du restaurant'),
    ).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Voir le don' })).toHaveAttribute(
      'href',
      `/donations/${DONATION_ID}`,
    );
    expect(invalidate).toHaveBeenCalledWith({ queryKey: ['donations'] });
  });

  it('affiche la distance en kilomètres au-delà d’un kilomètre', async () => {
    signInAs('ASSOCIATION');
    renderRealtime();
    const client = await connectClient();

    act(() => client.subscriptions.get('/user/queue/notifications')!(push({ distanceM: 3300 })));

    expect(
      await screen.findByText('Nouveau don à 3,3 km : Couscous du restaurant'),
    ).toBeInTheDocument();
  });

  it('reste lisible si la distance est inconnue', async () => {
    signInAs('ASSOCIATION');
    renderRealtime();
    const client = await connectClient();

    act(() => client.subscriptions.get('/user/queue/notifications')!(push({ distanceM: null })));

    expect(
      await screen.findByText('Nouveau don près de chez vous : Couscous du restaurant'),
    ).toBeInTheDocument();
  });

  it('met à jour la carte quand un don apparaît sur /topic/donations, sans alerte', async () => {
    signInAs('ASSOCIATION');
    const { invalidate } = renderRealtime();
    const client = await connectClient();
    invalidate.mockClear();

    act(() => client.subscriptions.get('/topic/donations')!({ body: '{}' }));

    expect(invalidate).toHaveBeenCalledWith({ queryKey: ['donations'] });
    expect(screen.queryByRole('link', { name: 'Voir le don' })).not.toBeInTheDocument();
  });

  it('annonce les dons arrivés pendant l’absence à la reconnexion', async () => {
    server.use(
      http.get('/api/notifications', () =>
        HttpResponse.json({
          content: [
            {
              id: 'n1',
              type: 'donation.created',
              read: false,
              createdAt: new Date(Date.now() - 300_000).toISOString(),
            },
            {
              id: 'n2',
              type: 'donation.created',
              read: false,
              createdAt: new Date(Date.now() - 360_000).toISOString(),
            },
            {
              id: 'n3',
              type: 'donation.created',
              read: true,
              createdAt: new Date(Date.now() - 400_000).toISOString(),
            },
          ],
          page: 0,
          size: 20,
          totalElements: 3,
          totalPages: 1,
        }),
      ),
    );
    signInAs('ASSOCIATION');
    renderRealtime();

    await connectClient();

    expect(
      await screen.findByText('2 nouveaux dons sont arrivés pendant votre absence.'),
    ).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Voir la carte des dons' })).toHaveAttribute(
      'href',
      '/donations',
    );
  });

  it('compte aussi les dons élargis manqués pendant l’absence', async () => {
    const stale = new Date(Date.now() - 300_000).toISOString();
    server.use(
      http.get('/api/notifications', () =>
        HttpResponse.json({
          content: [
            { id: 'n1', type: 'donation.created', read: false, createdAt: stale },
            { id: 'n2', type: 'donation.widened', read: false, createdAt: stale },
            { id: 'n3', type: 'donation.widened', read: true, createdAt: stale },
          ],
          page: 0,
          size: 20,
          totalElements: 3,
          totalPages: 1,
        }),
      ),
    );
    signInAs('ASSOCIATION');
    renderRealtime();

    await connectClient();

    expect(
      await screen.findByText('2 nouveaux dons sont arrivés pendant votre absence.'),
    ).toBeInTheDocument();
  });

  it('n’annonce pas deux fois les mêmes dons manqués après une coupure réseau', async () => {
    const stale = new Date(Date.now() - 300_000).toISOString();
    server.use(
      http.get('/api/notifications', () =>
        HttpResponse.json({
          content: [{ id: 'n1', type: 'donation.created', read: false, createdAt: stale }],
          page: 0,
          size: 20,
          totalElements: 1,
          totalPages: 1,
        }),
      ),
    );
    signInAs('ASSOCIATION');
    renderRealtime();

    await connectClient();
    expect(
      await screen.findByText('1 nouveau don est arrivé pendant votre absence.'),
    ).toBeInTheDocument();
    act(() => useToasts.getState().clear());
    await connectClient(); // reconnexion automatique : mêmes données côté serveur

    expect(screen.queryByText(/pendant votre absence/)).not.toBeInTheDocument();
  });

  it('ferme la connexion à la déconnexion', () => {
    signInAs('ASSOCIATION');
    const { unmount } = renderRealtime();

    unmount();

    expect(clients[0].deactivated).toBe(true);
  });

  it('une alerte se ferme avec le bouton Fermer', async () => {
    signInAs('ASSOCIATION');
    renderRealtime();
    const client = await connectClient();
    act(() => client.subscriptions.get('/user/queue/notifications')!(push()));
    await screen.findByText('Nouveau don à 800 m : Couscous du restaurant');

    await act(async () => screen.getByRole('button', { name: 'Fermer' }).click());

    expect(
      screen.queryByText('Nouveau don à 800 m : Couscous du restaurant'),
    ).not.toBeInTheDocument();
  });
});
