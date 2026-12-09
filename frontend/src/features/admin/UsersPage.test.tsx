import { render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { http, HttpResponse } from 'msw';
import '../../shared/i18n/i18n';
import UsersPage from './UsersPage';
import { server } from '../../mocks/server';
import { lastStatusChange } from '../../mocks/handlers';

function renderPage() {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  render(
    <QueryClientProvider client={client}>
      <UsersPage />
    </QueryClientProvider>,
  );
}

async function cardOf(name: string) {
  return (await screen.findByText(name)).closest('article')!;
}

describe('UsersPage', () => {
  it('liste les comptes avec leur type et leur statut', async () => {
    renderPage();

    const donor = await cardOf('Restaurant Dar Zitoun');
    expect(within(donor).getByText('Actif')).toBeInTheDocument();
    expect(within(donor).getByText(/Donateur/)).toBeInTheDocument();
    const association = await cardOf('Association Al Amal'); // nom légal des associations
    expect(within(association).getByText('Suspendu')).toBeInTheDocument();
  });

  it('suspend un compte actif avec un motif obligatoire', async () => {
    renderPage();
    const card = await cardOf('Restaurant Dar Zitoun');

    await userEvent.click(within(card).getByRole('button', { name: 'Suspendre' }));
    await userEvent.click(within(card).getByRole('button', { name: 'Confirmer' }));
    expect(within(card).getByRole('alert')).toBeInTheDocument(); // motif manquant : rien n'est envoyé
    expect(lastStatusChange).toBeNull();

    await userEvent.type(within(card).getByLabelText('Motif de la suspension'), 'Revente de dons');
    await userEvent.click(within(card).getByRole('button', { name: 'Confirmer' }));

    await vi.waitFor(() =>
      expect(
        within(screen.getByText('Restaurant Dar Zitoun').closest('article')!).getByText('Suspendu'),
      ).toBeInTheDocument(),
    );
    expect(lastStatusChange).toEqual({
      id: '00000000-0000-0000-0000-000000000501',
      status: 'SUSPENDED',
      reason: 'Revente de dons',
    });
  });

  it('réactive un compte suspendu sans demander de motif', async () => {
    renderPage();
    const card = await cardOf('Association Al Amal');

    await userEvent.click(within(card).getByRole('button', { name: 'Réactiver' }));

    await vi.waitFor(() =>
      expect(
        within(screen.getByText('Association Al Amal').closest('article')!).getByText('Actif'),
      ).toBeInTheDocument(),
    );
    expect(lastStatusChange?.status).toBe('ACTIVE');
  });

  it('propose de bannir, mais jamais de modifier le compte d’un administrateur', async () => {
    renderPage();
    const suspended = await cardOf('Association Al Amal');
    expect(within(suspended).getByRole('button', { name: 'Bannir' })).toBeInTheDocument();

    const admin = await cardOf('Admin N3awen');
    expect(within(admin).queryByRole('button')).not.toBeInTheDocument();
  });

  it('filtre par statut', async () => {
    renderPage();
    await cardOf('Restaurant Dar Zitoun');

    await userEvent.selectOptions(screen.getByLabelText('Statut'), 'SUSPENDED');

    await vi.waitFor(() =>
      expect(screen.queryByText('Restaurant Dar Zitoun')).not.toBeInTheDocument(),
    );
    expect(screen.getByText('Association Al Amal')).toBeInTheDocument();
  });

  it('affiche l’erreur quand le statut a changé entre-temps (409)', async () => {
    server.use(
      http.patch('/api/admin/users/:id/status', () =>
        HttpResponse.json({ status: 409, code: 'INVALID_STATUS_TRANSITION' }, { status: 409 }),
      ),
    );
    renderPage();
    const card = await cardOf('Association Al Amal');

    await userEvent.click(within(card).getByRole('button', { name: 'Réactiver' }));

    expect(await within(card).findByRole('alert')).toHaveTextContent(
      "Ce changement de statut n'est pas possible",
    );
  });
});
