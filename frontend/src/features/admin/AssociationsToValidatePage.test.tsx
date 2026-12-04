import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { http, HttpResponse } from 'msw';
import '../../shared/i18n/i18n';
import AssociationsToValidatePage from './AssociationsToValidatePage';
import { server } from '../../mocks/server';

function renderPage() {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  render(
    <QueryClientProvider client={client}>
      <AssociationsToValidatePage />
    </QueryClientProvider>,
  );
}

describe('AssociationsToValidatePage', () => {
  it('liste le dossier en attente puis le retire après validation', async () => {
    renderPage();
    expect(await screen.findByText('Association Nour pour la solidarité')).toBeInTheDocument();
    expect(screen.getByText('REC-2020-045')).toBeInTheDocument();

    await userEvent.click(screen.getByRole('button', { name: 'Valider' }));

    expect(await screen.findByText('Aucun dossier en attente.')).toBeInTheDocument();
  });

  it('exige un motif pour refuser et envoie la décision', async () => {
    let body: unknown;
    server.use(
      http.patch('/api/admin/associations/:id/verification', async ({ request }) => {
        body = await request.json();
        return new HttpResponse(null, { status: 204 });
      }),
    );
    renderPage();
    await userEvent.click(await screen.findByRole('button', { name: 'Refuser' }));
    await userEvent.click(screen.getByRole('button', { name: 'Confirmer' }));
    expect(await screen.findByRole('alert')).toHaveTextContent('Ce champ est obligatoire.');

    await userEvent.type(screen.getByLabelText(/Motif/), 'Récépissé illisible');
    await userEvent.click(screen.getByRole('button', { name: 'Confirmer' }));

    await vi.waitFor(() =>
      expect(body).toEqual({ decision: 'REJECTED', reason: 'Récépissé illisible' }),
    );
  });

  it("affiche l'erreur si le dossier a déjà été traité", async () => {
    server.use(
      http.patch('/api/admin/associations/:id/verification', () =>
        HttpResponse.json({ status: 409, code: 'VERIFICATION_NOT_PENDING' }, { status: 409 }),
      ),
    );
    renderPage();
    await userEvent.click(await screen.findByRole('button', { name: 'Valider' }));

    expect(await screen.findByRole('alert')).toHaveTextContent('déjà été traité');
  });
});
