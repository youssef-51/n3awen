import { render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { http, HttpResponse } from 'msw';
import '../../shared/i18n/i18n';
import BlockedAssociationsPage from './BlockedAssociationsPage';
import { server } from '../../mocks/server';

function renderPage() {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  render(
    <QueryClientProvider client={client}>
      <BlockedAssociationsPage />
    </QueryClientProvider>,
  );
}

describe('BlockedAssociationsPage', () => {
  it('liste les associations bloquées et signale la récidive à partir de 3 blocages en 90 jours', async () => {
    renderPage();

    const alAmal = (await screen.findByText('Association Al Amal')).closest('article')!;
    expect(within(alAmal).getByText('1 blocage sur 90 jours')).toBeInTheDocument();
    expect(within(alAmal).queryByRole('note')).not.toBeInTheDocument();

    const tilila = screen.getByText('Association Tilila').closest('article')!;
    expect(within(tilila).getByText('3 blocages sur 90 jours')).toBeInTheDocument();
    expect(within(tilila).getByRole('note')).toHaveTextContent('plus de blocage automatique');
  });

  it('lève le blocage avant terme puis retire l’association de la liste', async () => {
    renderPage();
    const card = (await screen.findByText('Association Al Amal')).closest('article')!;

    await userEvent.click(within(card).getByRole('button', { name: 'Lever le blocage' }));

    await vi.waitFor(() =>
      expect(screen.queryByText('Association Al Amal')).not.toBeInTheDocument(),
    );
    expect(screen.getByText('Association Tilila')).toBeInTheDocument();
  });

  it('affiche l’erreur quand le blocage vient déjà de se terminer', async () => {
    server.use(
      http.delete('/api/admin/associations/:id/block', () =>
        HttpResponse.json({ status: 409, code: 'ASSOCIATION_NOT_BLOCKED' }, { status: 409 }),
      ),
    );
    renderPage();
    const card = (await screen.findByText('Association Al Amal')).closest('article')!;

    await userEvent.click(within(card).getByRole('button', { name: 'Lever le blocage' }));

    expect(await within(card).findByRole('alert')).toHaveTextContent("n'est pas (ou plus) bloquée");
  });

  it('indique quand aucune association n’est bloquée', async () => {
    server.use(http.get('/api/admin/associations/blocked', () => HttpResponse.json([])));
    renderPage();

    expect(
      await screen.findByText("Aucune association n'est bloquée en ce moment."),
    ).toBeInTheDocument();
  });
});
