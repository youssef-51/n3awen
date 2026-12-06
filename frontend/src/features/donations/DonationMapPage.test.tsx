import type { ReactNode } from 'react';
import { render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { MemoryRouter } from 'react-router-dom';
import { http, HttpResponse } from 'msw';
import { vi } from 'vitest';
import '../../shared/i18n/i18n';
import DonationMapPage from './DonationMapPage';
import { server } from '../../mocks/server';

// Leaflet a besoin d'un vrai navigateur (dimensions, canvas) : on remplace seulement les composants de carte.
vi.mock('react-leaflet', () => ({
  MapContainer: ({ children }: { children: ReactNode }) => <div data-testid="map">{children}</div>,
  TileLayer: () => null,
  CircleMarker: ({ children }: { children: ReactNode }) => <div>{children}</div>,
  Popup: ({ children }: { children: ReactNode }) => <div>{children}</div>,
  useMap: () => ({ setView: vi.fn() }),
}));

function renderPage() {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  render(
    <MemoryRouter>
      <QueryClientProvider client={client}>
        <DonationMapPage />
      </QueryClientProvider>
    </MemoryRouter>,
  );
}

describe('DonationMapPage', () => {
  it('affiche les dons proches avec leur distance', async () => {
    renderPage();
    const list = await screen.findByRole('list', { name: 'Dons près de vous' });
    expect(await within(list).findByText('Couscous du restaurant')).toBeInTheDocument();
    expect(within(list).getByText('Pain du jour')).toBeInTheDocument();
    expect(within(list).getByText(/à 1.2 km/)).toBeInTheDocument();
  });

  it('marque urgent un don qui expire dans moins d’une heure et filtre par urgence', async () => {
    renderPage();
    const list = await screen.findByRole('list', { name: 'Dons près de vous' });
    expect(await within(list).findByText('Urgent')).toBeInTheDocument();

    await userEvent.click(screen.getByLabelText('Urgent (< 1 h)'));

    await vi.waitFor(() =>
      expect(within(list).queryByText('Pain du jour')).not.toBeInTheDocument(),
    );
    expect(within(list).getByText('Couscous du restaurant')).toBeInTheDocument();
  });

  it('filtre par type', async () => {
    renderPage();
    const list = await screen.findByRole('list', { name: 'Dons près de vous' });
    await within(list).findByText('Pain du jour');
    await userEvent.selectOptions(screen.getByLabelText('Type'), 'PAIN');

    await vi.waitFor(() =>
      expect(within(list).queryByText('Couscous du restaurant')).not.toBeInTheDocument(),
    );
    expect(within(list).getByText('Pain du jour')).toBeInTheDocument();
  });

  it('invite à faire vérifier l’association quand l’API répond 403', async () => {
    server.use(
      http.get('/api/donations', () =>
        HttpResponse.json({ status: 403, code: 'ACCOUNT_NOT_ACTIVE' }, { status: 403 }),
      ),
    );
    renderPage();

    expect(await screen.findByRole('alert')).toHaveTextContent('doit être vérifiée');
    expect(screen.getByRole('link', { name: /état de mon dossier/ })).toHaveAttribute(
      'href',
      '/association/verification',
    );
  });
});

describe('DonationMapPage : position du navigateur et consentement (loi 09-08)', () => {
  it('sans consentement, propose d’ouvrir le profil au lieu du bouton « Me localiser »', async () => {
    renderPage();

    expect(
      await screen.findByText(/autorisez la géolocalisation dans votre profil/),
    ).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Ouvrir mon profil' })).toHaveAttribute(
      'href',
      '/profile',
    );
    expect(screen.queryByRole('button', { name: 'Me localiser' })).not.toBeInTheDocument();
  });

  it('avec le consentement, le bouton « Me localiser » est disponible', async () => {
    server.use(
      http.get('/api/users/me', () =>
        HttpResponse.json({
          id: 'u',
          type: 'ASSOCIATION',
          name: 'A',
          email: 'a@x.ma',
          geolocationConsent: true,
        }),
      ),
    );
    renderPage();

    expect(await screen.findByRole('button', { name: 'Me localiser' })).toBeInTheDocument();
    expect(screen.queryByText(/autorisez la géolocalisation/)).not.toBeInTheDocument();
  });
});
