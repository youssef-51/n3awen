import { render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { http, HttpResponse } from 'msw';
import '../../shared/i18n/i18n';
import ReportsPage from './ReportsPage';
import { server } from '../../mocks/server';
import { lastReportDecision, lastVisibilityChange } from '../../mocks/handlers';

function renderPage() {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  render(
    <QueryClientProvider client={client}>
      <ReportsPage />
    </QueryClientProvider>,
  );
}

async function cardOf(title: string) {
  return (await screen.findByText(title)).closest('article')!;
}

describe('ReportsPage', () => {
  it("liste les signalements en attente avec le motif, l'auteur et l'état du don", async () => {
    renderPage();

    const card = await cardOf('Couscous du restaurant');
    expect(within(card).getByText('Don en ligne')).toBeInTheDocument();
    expect(within(card).getByText('Produit périmé ou avarié')).toBeInTheDocument();
    expect(within(card).getByText('Le couscous sentait mauvais')).toBeInTheDocument();
    expect(within(card).getByText(/Association Al Amal/)).toBeInTheDocument();
    const hidden = await cardOf('Pain du jour');
    expect(within(hidden).getByText('Don masqué')).toBeInTheDocument();
  });

  it('accepte un signalement sans toucher au don', async () => {
    renderPage();
    const card = await cardOf('Couscous du restaurant');

    await userEvent.click(within(card).getByRole('button', { name: 'Accepter' }));

    await vi.waitFor(() =>
      expect(screen.queryByText('Couscous du restaurant')).not.toBeInTheDocument(),
    );
    expect(lastReportDecision).toEqual({
      id: '00000000-0000-0000-0000-000000007001',
      decision: 'ACCEPTED',
    });
    expect(lastVisibilityChange).toBeNull();
  });

  it('rejette un signalement', async () => {
    renderPage();
    const card = await cardOf('Couscous du restaurant');

    await userEvent.click(within(card).getByRole('button', { name: 'Rejeter' }));

    await vi.waitFor(() =>
      expect(screen.queryByText('Couscous du restaurant')).not.toBeInTheDocument(),
    );
    expect(lastReportDecision?.decision).toBe('REJECTED');
  });

  it('masque un don avec un motif obligatoire', async () => {
    renderPage();
    const card = await cardOf('Couscous du restaurant');

    await userEvent.click(within(card).getByRole('button', { name: 'Masquer le don' }));
    await userEvent.click(within(card).getByRole('button', { name: 'Confirmer' }));
    expect(within(card).getByRole('alert')).toBeInTheDocument(); // motif manquant : rien n'est envoyé
    expect(lastVisibilityChange).toBeNull();

    await userEvent.type(within(card).getByLabelText('Motif du masquage'), 'Photo trompeuse');
    await userEvent.click(within(card).getByRole('button', { name: 'Confirmer' }));

    await vi.waitFor(() => expect(lastVisibilityChange).not.toBeNull());
    expect(lastVisibilityChange).toEqual({
      id: '00000000-0000-0000-0000-000000001001',
      hidden: true,
      delete: false,
      reason: 'Photo trompeuse',
    });
    // Ses signalements en attente sont acceptés : la ligne quitte la file
    await vi.waitFor(() =>
      expect(screen.queryByText('Couscous du restaurant')).not.toBeInTheDocument(),
    );
  });

  it('supprime un don masqué avec un motif', async () => {
    renderPage();
    const card = await cardOf('Pain du jour');

    await userEvent.click(within(card).getByRole('button', { name: 'Supprimer le don' }));
    await userEvent.type(
      within(card).getByLabelText('Motif de la suppression'),
      'Contenu inapproprié',
    );
    await userEvent.click(within(card).getByRole('button', { name: 'Confirmer' }));

    await vi.waitFor(() => expect(lastVisibilityChange?.delete).toBe(true));
    expect(lastVisibilityChange?.reason).toBe('Contenu inapproprié');
  });

  it('rétablit un don masqué sans demander de motif', async () => {
    renderPage();
    const card = await cardOf('Pain du jour');
    expect(within(card).queryByRole('button', { name: 'Masquer le don' })).not.toBeInTheDocument();

    await userEvent.click(within(card).getByRole('button', { name: 'Rétablir le don' }));

    await vi.waitFor(() => expect(screen.queryByText('Pain du jour')).not.toBeInTheDocument());
    expect(lastVisibilityChange).toEqual({
      id: '00000000-0000-0000-0000-000000001002',
      hidden: false,
    });
  });

  it("rejeter le signalement d'un don masqué le rétablit quand il repasse sous 3 en attente", async () => {
    renderPage();
    const card = await cardOf('Pain du jour');

    await userEvent.click(within(card).getByRole('button', { name: 'Rejeter' }));

    await vi.waitFor(() => expect(screen.queryByText('Pain du jour')).not.toBeInTheDocument());
    await userEvent.selectOptions(screen.getByLabelText('Signalements'), 'REJECTED');
    const rejected = await cardOf('Pain du jour');
    expect(within(rejected).getByText('Don en ligne')).toBeInTheDocument(); // plus masqué
    expect(lastVisibilityChange).toBeNull(); // le rétablissement vient du serveur, pas d'un second appel
  });

  it('affiche les signalements déjà traités avec leur filtre', async () => {
    renderPage();
    await cardOf('Couscous du restaurant');

    await userEvent.selectOptions(screen.getByLabelText('Signalements'), 'REJECTED');

    expect(await screen.findByText('Aucun signalement.')).toBeInTheDocument();
  });

  it("explique qu'un signalement vient d'être traité par un autre admin (409)", async () => {
    server.use(
      http.patch('/api/admin/reports/:id', () =>
        HttpResponse.json(
          {
            code: 'INVALID_STATUS_TRANSITION',
            message: 'x',
            status: 409,
            path: '/',
            timestamp: 't',
          },
          { status: 409 },
        ),
      ),
    );
    renderPage();
    const card = await cardOf('Couscous du restaurant');

    await userEvent.click(within(card).getByRole('button', { name: 'Accepter' }));

    expect(await screen.findByRole('alert')).toHaveTextContent("vient d'être traité");
  });
});
