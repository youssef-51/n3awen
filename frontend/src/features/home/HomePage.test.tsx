import { render, screen, within } from '@testing-library/react';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { MemoryRouter } from 'react-router-dom';
import { http, HttpResponse } from 'msw';
import '../../shared/i18n/i18n';
import { setLanguage } from '../../shared/i18n/i18n';
import { server } from '../../mocks/server';
import HomePage from './HomePage';

function renderHome() {
  render(
    <QueryClientProvider
      client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}
    >
      <MemoryRouter>
        <HomePage />
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

afterEach(() => setLanguage('fr'));

describe('HomePage : visiteur', () => {
  it("explique la mission, montre l'impact en direct et les derniers dons, et propose de s'inscrire", async () => {
    renderHome();

    expect(screen.getByRole('heading', { level: 1 })).toHaveTextContent(
      'Ce qui reste de la journée peut nourrir quelqu’un ce soir.'.replace('’', "'"),
    );
    expect(
      screen.getByText(/relie les restaurants, boulangeries et particuliers/),
    ).toBeInTheDocument();
    expect(screen.getByRole('img', { name: /arche ornée de zellige/ })).toBeInTheDocument();

    const impact = await screen.findByRole('region', { name: 'Notre impact à Marrakech' });
    expect(within(impact).getByText('kg sauvés').previousSibling).toHaveTextContent('1 240');
    expect(within(impact).getByText('repas').previousSibling).toHaveTextContent('2 480');
    expect(within(impact).getByText('kg de CO2 évités').previousSibling).toHaveTextContent('3 100');
    expect(within(impact).getByText('dons collectés').previousSibling).toHaveTextContent('310');

    const latest = await screen.findByRole('region', { name: 'Derniers dons' });
    const items = within(latest).getAllByRole('listitem');
    expect(items).toHaveLength(3);
    expect(items[0]).toHaveTextContent('Couscous du vendredi');
    expect(items[0]).toHaveTextContent('Plat · Guéliz');
    expect(items[2]).toHaveTextContent('Cageots de fruits');
    expect(items[2]).toHaveTextContent('Fruits'); // pas de quartier : rien d'inventé

    expect(screen.getByRole('link', { name: 'Créer un compte' })).toHaveAttribute(
      'href',
      '/register',
    );
    expect(screen.getByRole('link', { name: 'Se connecter' })).toHaveAttribute('href', '/login');
  });

  it("n'affiche aucune donnée personnelle : seulement titre, type, quartier et date", async () => {
    server.use(
      http.get('/api/public/latest-donations', () =>
        HttpResponse.json([
          {
            title: 'Pain',
            type: 'PAIN',
            quartier: 'Agdal',
            createdAt: '2026-12-18T09:30:00Z',
            donorName: 'Boulangerie Secrète',
            address: '12 rue Privée',
          },
        ]),
      ),
    );
    renderHome();

    const latest = await screen.findByRole('region', { name: 'Derniers dons' });
    expect(latest).not.toHaveTextContent('Boulangerie Secrète');
    expect(latest).not.toHaveTextContent('rue Privée');
  });

  it("dit qu'il n'y a pas encore de don, sans erreur", async () => {
    server.use(http.get('/api/public/latest-donations', () => HttpResponse.json([])));
    renderHome();

    expect(await screen.findByText('Aucun don pour le moment.')).toBeInTheDocument();
  });

  it("reste utilisable quand l'impact ou les derniers dons ne se chargent pas", async () => {
    server.use(
      http.get('/api/public/impact', () => new HttpResponse(null, { status: 500 })),
      http.get('/api/public/latest-donations', () => new HttpResponse(null, { status: 500 })),
    );
    renderHome();

    expect(await screen.findByRole('link', { name: 'Créer un compte' })).toBeInTheDocument();
    expect(
      screen.queryByRole('region', { name: 'Notre impact à Marrakech' }),
    ).not.toBeInTheDocument();
    expect(screen.queryByRole('region', { name: 'Derniers dons' })).not.toBeInTheDocument();
  });

  it('traduit le quartier et la page en arabe', async () => {
    setLanguage('ar');
    renderHome();

    const latest = await screen.findByRole('region', { name: 'آخر التبرعات' });
    expect(within(latest).getAllByRole('listitem')[0]).not.toHaveTextContent('Guéliz');
  });
});
