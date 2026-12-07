import { render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { http, HttpResponse } from 'msw';
import '../../shared/i18n/i18n';
import DisputesPage from './DisputesPage';
import { server } from '../../mocks/server';
import { lastDisputeAnswer } from '../../mocks/handlers';
import { openDispute } from '../../shared/api/disputes';

const RESERVATION_ID = '00000000-0000-0000-0000-000000002003';

function renderPage() {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  render(
    <QueryClientProvider client={client}>
      <DisputesPage />
    </QueryClientProvider>,
  );
}

describe('DisputesPage', () => {
  it('affiche un message quand aucune réclamation n’attend', async () => {
    renderPage();

    expect(await screen.findByText('Aucune réclamation en attente.')).toBeInTheDocument();
  });

  it('liste la réclamation avec l’association, le donateur et le motif', async () => {
    await openDispute(RESERVATION_ID, 'Nous étions devant la porte');
    renderPage();

    const card = (await screen.findByRole('heading', { name: 'Viennoiseries' })).closest(
      'article',
    )!;
    expect(
      within(card).getByText('Association Al Amal · don de Boulangerie Atlas'),
    ).toBeInTheDocument();
    expect(within(card).getByText('Nous étions devant la porte')).toBeInTheDocument();
  });

  it('indique l’absence de motif', async () => {
    await openDispute(RESERVATION_ID);
    renderPage();

    expect(await screen.findByText('Aucun motif indiqué.')).toBeInTheDocument();
  });

  it('donne raison à l’association puis retire la réclamation de la liste', async () => {
    await openDispute(RESERVATION_ID);
    renderPage();

    await userEvent.click(
      await screen.findByRole('button', { name: "Donner raison à l'association" }),
    );

    expect(await screen.findByText('Aucune réclamation en attente.')).toBeInTheDocument();
    expect(lastDisputeAnswer).toEqual({ by: 'ADMIN', value: true });
  });

  it('maintient la non-collecte puis retire la réclamation de la liste', async () => {
    await openDispute(RESERVATION_ID);
    renderPage();

    await userEvent.click(await screen.findByRole('button', { name: 'Maintenir la non-collecte' }));

    await waitFor(() => expect(lastDisputeAnswer).toEqual({ by: 'ADMIN', value: false }));
    expect(await screen.findByText('Aucune réclamation en attente.')).toBeInTheDocument();
  });

  it('affiche l’erreur quand le donateur a déjà répondu', async () => {
    await openDispute(RESERVATION_ID);
    server.use(
      http.post('/api/admin/disputes/:id/resolve', () =>
        HttpResponse.json(
          { status: 409, code: 'NO_PENDING_DISPUTE', message: 'x' },
          { status: 409 },
        ),
      ),
    );
    renderPage();

    await userEvent.click(await screen.findByRole('button', { name: 'Maintenir la non-collecte' }));

    expect(await screen.findByRole('alert')).toHaveTextContent(
      "Aucune réclamation n'est en attente pour cette réservation.",
    );
  });
});
