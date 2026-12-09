import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import '../../shared/i18n/i18n';
import DonationDetailPage from './DonationDetailPage';
import { ReportDonation } from './ReportDonation';
import { lastReport } from '../../mocks/handlers';
import { useSession } from '../../shared/auth/session';

const DONATION_ID = '00000000-0000-0000-0000-000000001002';

function renderReport(role: 'ASSOCIATION' | 'DONOR') {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  render(
    <QueryClientProvider client={client}>
      <ReportDonation donationId={DONATION_ID} role={role} />
    </QueryClientProvider>,
  );
}

describe('ReportDonation', () => {
  it('propose à une association les motifs qui concernent le don', async () => {
    renderReport('ASSOCIATION');
    await userEvent.click(screen.getByRole('button', { name: 'Signaler' }));

    const options = screen.getAllByRole('option').map((o) => o.textContent);
    expect(options).toEqual([
      'Choisir un motif',
      'Produit périmé ou avarié',
      'Informations trompeuses sur le don',
      'Autre motif',
    ]);
  });

  it('propose à un donateur de signaler l’association ou une revente', async () => {
    renderReport('DONOR');
    await userEvent.click(screen.getByRole('button', { name: 'Signaler' }));

    const options = screen.getAllByRole('option').map((o) => o.textContent);
    expect(options).toEqual([
      'Choisir un motif',
      "L'association ne s'est pas présentée",
      'Revente suspectée',
      'Autre motif',
    ]);
  });

  it('envoie le motif et le commentaire, puis remercie', async () => {
    renderReport('ASSOCIATION');
    await userEvent.click(screen.getByRole('button', { name: 'Signaler' }));

    await userEvent.selectOptions(screen.getByLabelText('Motif'), 'PRODUIT_PERIME');
    await userEvent.type(screen.getByLabelText('Précisions (facultatif)'), '  Odeur suspecte ');
    await userEvent.click(screen.getByRole('button', { name: 'Envoyer le signalement' }));

    expect(await screen.findByRole('status')).toHaveTextContent('votre signalement a été transmis');
    expect(lastReport).toEqual({
      donationId: DONATION_ID,
      reason: 'PRODUIT_PERIME',
      comment: 'Odeur suspecte',
    });
    expect(screen.queryByRole('button', { name: 'Signaler' })).not.toBeInTheDocument();
  });

  it('demande un motif avant d’envoyer', async () => {
    renderReport('ASSOCIATION');
    await userEvent.click(screen.getByRole('button', { name: 'Signaler' }));

    await userEvent.click(screen.getByRole('button', { name: 'Envoyer le signalement' }));

    expect(screen.getByRole('alert')).toHaveTextContent('Choisissez un motif.');
    expect(lastReport).toBeNull();
  });

  it('explique qu’un don ne peut être signalé qu’une fois par compte (409)', async () => {
    const { rerender } = render(
      <QueryClientProvider
        client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}
      >
        <ReportDonation donationId={DONATION_ID} role="ASSOCIATION" />
      </QueryClientProvider>,
    );
    await userEvent.click(screen.getByRole('button', { name: 'Signaler' }));
    await userEvent.selectOptions(screen.getByLabelText('Motif'), 'AUTRE');
    await userEvent.click(screen.getByRole('button', { name: 'Envoyer le signalement' }));
    await screen.findByRole('status');

    // Deuxième signalement du même don (page rechargée) : le serveur refuse
    rerender(
      <QueryClientProvider
        client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}
      >
        <ReportDonation key="reload" donationId={DONATION_ID} role="ASSOCIATION" />
      </QueryClientProvider>,
    );
    await userEvent.click(screen.getByRole('button', { name: 'Signaler' }));
    await userEvent.selectOptions(screen.getByLabelText('Motif'), 'AUTRE');
    await userEvent.click(screen.getByRole('button', { name: 'Envoyer le signalement' }));

    expect(await screen.findByRole('alert')).toHaveTextContent('Vous avez déjà signalé ce don.');
  });

  it('annuler referme le formulaire sans rien envoyer', async () => {
    renderReport('ASSOCIATION');
    await userEvent.click(screen.getByRole('button', { name: 'Signaler' }));
    await userEvent.click(screen.getByRole('button', { name: 'Annuler' }));

    expect(screen.getByRole('button', { name: 'Signaler' })).toBeInTheDocument();
    expect(lastReport).toBeNull();
  });
});

describe('Détail du don', () => {
  afterEach(() => useSession.getState().signOut());

  function renderDetail() {
    const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
    render(
      <MemoryRouter initialEntries={[`/donations/${DONATION_ID}`]}>
        <QueryClientProvider client={client}>
          <Routes>
            <Route path="/donations/:id" element={<DonationDetailPage />} />
          </Routes>
        </QueryClientProvider>
      </MemoryRouter>,
    );
  }

  it('propose « Signaler » à une association', async () => {
    useSession
      .getState()
      .signIn({ accessToken: 't', refreshToken: 'r', role: 'ASSOCIATION' } as never);
    renderDetail();

    expect(await screen.findByRole('heading', { name: 'Pain du jour' })).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Signaler' })).toBeInTheDocument();
  });

  it('ne le propose pas à un administrateur', async () => {
    useSession.getState().signIn({ accessToken: 't', refreshToken: 'r', role: 'ADMIN' } as never);
    renderDetail();

    expect(await screen.findByRole('heading', { name: 'Pain du jour' })).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Signaler' })).not.toBeInTheDocument();
  });
});
