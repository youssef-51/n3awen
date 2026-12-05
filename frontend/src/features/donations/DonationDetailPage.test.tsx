import { render, screen } from '@testing-library/react';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { http, HttpResponse } from 'msw';
import '../../shared/i18n/i18n';
import DonationDetailPage from './DonationDetailPage';
import { server } from '../../mocks/server';

const AVAILABLE_ID = '00000000-0000-0000-0000-000000001002';
const RESERVED_BY_ME_ID = '00000000-0000-0000-0000-000000001001';

function renderPage(id: string) {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  render(
    <MemoryRouter initialEntries={[`/donations/${id}`]}>
      <QueryClientProvider client={client}>
        <Routes>
          <Route path="/donations/:id" element={<DonationDetailPage />} />
        </Routes>
      </QueryClientProvider>
    </MemoryRouter>,
  );
}

describe('DonationDetailPage', () => {
  it('affiche le détail d’un don disponible, sans téléphone, avec un bouton Réserver', async () => {
    renderPage(AVAILABLE_ID);

    expect(await screen.findByRole('heading', { name: 'Pain du jour' })).toBeInTheDocument();
    expect(screen.getByText('Disponible')).toBeInTheDocument();
    expect(screen.getByText('à 2.8 km')).toBeInTheDocument();
    expect(screen.getByText('Boulangerie Guéliz')).toBeInTheDocument();
    expect(screen.getByText('GLUTEN')).toBeInTheDocument();
    expect(screen.getByText('Au chaud')).toBeInTheDocument();
    expect(screen.getByText(/visible après la réservation/)).toBeInTheDocument();
    expect(screen.queryByRole('link', { name: /\+212/ })).not.toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Réserver' })).toBeInTheDocument();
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
});
