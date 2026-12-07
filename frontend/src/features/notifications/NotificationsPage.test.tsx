import { render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { http, HttpResponse } from 'msw';
import '../../shared/i18n/i18n';
import NotificationsPage from './NotificationsPage';
import { NotificationBell } from './NotificationBell';
import { server } from '../../mocks/server';
import { useSession } from '../../shared/auth/session';

function renderCenter(role: 'DONOR' | 'ASSOCIATION' = 'ASSOCIATION') {
  useSession.setState({ role, accessToken: 't', refreshToken: null });
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  render(
    <MemoryRouter initialEntries={['/notifications']}>
      <QueryClientProvider client={client}>
        <NotificationBell />
        <Routes>
          <Route path="/notifications" element={<NotificationsPage />} />
          <Route path="/donations/:id" element={<p>Fiche du don</p>} />
          <Route path="/me/donations" element={<p>Mes dons</p>} />
        </Routes>
      </QueryClientProvider>
    </MemoryRouter>,
  );
}

afterEach(() => {
  useSession.setState({ role: null, accessToken: null, refreshToken: null });
  window.localStorage.clear();
});

describe('NotificationsPage', () => {
  it('liste les notifications, non lues en gras, avec le badge du nombre de non lues', async () => {
    renderCenter();

    const first = await screen.findByRole('button', { name: /Pain du jour/ });
    expect(first).toHaveAttribute('data-unread', 'true');
    expect(first).toHaveClass('font-bold');
    expect(await screen.findByTestId('unread-badge')).toHaveTextContent('2');
  });

  it('marque une notification comme lue au clic et ouvre le don pour une association', async () => {
    const user = userEvent.setup();
    let markedRead: string | undefined;
    server.use(
      http.patch('/api/notifications/:id/read', ({ params }) => {
        markedRead = String(params.id);
        return new HttpResponse(null, { status: 204 });
      }),
    );
    renderCenter('ASSOCIATION');

    await user.click(await screen.findByRole('button', { name: /Couscous du restaurant/ }));

    expect(await screen.findByText('Fiche du don')).toBeInTheDocument();
    expect(markedRead).toBe('00000000-0000-0000-0000-000000003001');
  });

  it('renvoie le donateur vers ses dons', async () => {
    const user = userEvent.setup();
    renderCenter('DONOR');

    await user.click(await screen.findByRole('button', { name: /Pain du jour/ }));

    expect(await screen.findByText('Mes dons')).toBeInTheDocument();
  });

  it('« Tout marquer comme lu » vide le badge et désactive le bouton', async () => {
    const user = userEvent.setup();
    renderCenter();
    await screen.findByTestId('unread-badge');

    await user.click(screen.getByRole('button', { name: 'Tout marquer comme lu' }));

    await waitFor(() => expect(screen.queryByTestId('unread-badge')).not.toBeInTheDocument());
    expect(screen.getByRole('button', { name: 'Tout marquer comme lu' })).toBeDisabled();
    const items = screen.getAllByRole('button', { name: /Nouveau don/ });
    items.forEach((item) => expect(item).toHaveAttribute('data-unread', 'false'));
  });

  it('charge la page suivante avec « Voir plus »', async () => {
    const user = userEvent.setup();
    const make = (n: number) => ({
      id: `00000000-0000-0000-0000-00000000${String(n).padStart(4, '0')}`,
      type: 'donation.created',
      title: 'Nouveau don',
      message: `Don numéro ${n}`,
      read: true,
      createdAt: new Date().toISOString(),
    });
    server.use(
      http.get('/api/notifications', ({ request }) => {
        const page = Number(new URL(request.url).searchParams.get('page') ?? 0);
        return HttpResponse.json({
          content: page === 0 ? [make(1)] : [make(2)],
          page,
          size: 20,
          totalElements: 2,
          totalPages: 2,
        });
      }),
    );
    renderCenter();

    expect(await screen.findByText('Don numéro 1')).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Voir plus' }));

    expect(await screen.findByText('Don numéro 2')).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Voir plus' })).not.toBeInTheDocument();
  });

  it('affiche un message quand il n’y a aucune notification, et pas de badge', async () => {
    server.use(
      http.get('/api/notifications', () =>
        HttpResponse.json({ content: [], page: 0, size: 20, totalElements: 0, totalPages: 0 }),
      ),
      http.get('/api/notifications/unread-count', () => HttpResponse.json({ count: 0 })),
    );
    renderCenter();

    expect(await screen.findByText('Aucune notification pour le moment.')).toBeInTheDocument();
    expect(screen.queryByTestId('unread-badge')).not.toBeInTheDocument();
  });

  it('propose de réessayer quand le chargement échoue', async () => {
    server.use(http.get('/api/notifications', () => new HttpResponse(null, { status: 500 })));
    renderCenter();

    const alert = await screen.findByRole('alert');
    expect(within(alert).getByRole('button', { name: 'Réessayer' })).toBeInTheDocument();
  });

  it('mémorise le choix de couper le son', async () => {
    const user = userEvent.setup();
    renderCenter();

    await user.click(await screen.findByRole('checkbox', { name: 'Son' }));

    expect(window.localStorage.getItem('n3awen.notifications.muted')).toBe('1');
  });
});
