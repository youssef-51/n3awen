import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { AxiosError, type AxiosResponse } from 'axios';
import { vi } from 'vitest';
import '../../shared/i18n/i18n';
import VerificationPage from './VerificationPage';
import * as associations from '../../shared/api/associations';

// jsdom ne sait pas envoyer un FormData contenant un fichier via XHR : on remplace seulement l'envoi.
vi.mock('../../shared/api/associations', async (importOriginal) => ({
  ...(await importOriginal<typeof import('../../shared/api/associations')>()),
  submitVerification: vi.fn(),
}));
const submitVerification = vi.mocked(associations.submitVerification);

function renderPage() {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  render(
    <QueryClientProvider client={client}>
      <VerificationPage />
    </QueryClientProvider>,
  );
}

async function fillForm(registrationNumber = 'REC-123') {
  await userEvent.type(await screen.findByLabelText(/Date du récépissé/), '2020-05-01');
  await userEvent.type(screen.getByLabelText('Nom du responsable'), 'Fatima');
  await userEvent.type(screen.getByLabelText('Téléphone du responsable'), '0600000000');
  await userEvent.type(screen.getByLabelText('Adresse du local de distribution'), 'Rue 1, Guéliz');
  const number = screen.getByLabelText('Numéro du récépissé définitif');
  await userEvent.clear(number);
  await userEvent.type(number, registrationNumber);
}

describe('VerificationPage', () => {
  it('invite à déposer le dossier et exige le scan', async () => {
    renderPage();
    expect(await screen.findByRole('status')).toHaveTextContent('Déposez votre dossier');

    await fillForm();
    await userEvent.click(screen.getByRole('button', { name: 'Envoyer mon dossier' }));

    expect(await screen.findByText(/Ajoutez un fichier PDF, JPG ou PNG/)).toBeInTheDocument();
  });

  it('envoie le dossier avec le scan', async () => {
    submitVerification.mockResolvedValue({
      status: 'PENDING',
      dossierSubmitted: true,
      legalName: 'Association Al Amal',
      registrationNumber: 'REC-123',
    });
    renderPage();
    await fillForm();
    const file = new File(['%PDF-1'], 'recepisse.pdf', { type: 'application/pdf' });
    await userEvent.upload(screen.getByLabelText(/Scan du récépissé/), file);
    await userEvent.click(screen.getByRole('button', { name: 'Envoyer mon dossier' }));

    expect(await screen.findByText('Dossier envoyé. Réponse sous 48 h.')).toBeInTheDocument();
    const sent = submitVerification.mock.calls[0][0];
    expect(sent.get('registrationNumber')).toBe('REC-123');
    expect(sent.get('managerName')).toBe('Fatima');
    expect((sent.get('document') as File).name).toBe('recepisse.pdf');
  });

  it('affiche l’erreur si le numéro de récépissé est déjà pris', async () => {
    submitVerification.mockRejectedValue(
      new AxiosError('conflict', '409', undefined, undefined, {
        status: 409,
        data: { code: 'REGISTRATION_NUMBER_TAKEN' },
      } as AxiosResponse),
    );
    renderPage();
    await fillForm('DEJA-PRIS');
    const file = new File(['%PDF-1'], 'recepisse.pdf', { type: 'application/pdf' });
    await userEvent.upload(screen.getByLabelText(/Scan du récépissé/), file);
    await userEvent.click(screen.getByRole('button', { name: 'Envoyer mon dossier' }));

    expect(await screen.findByRole('alert')).toHaveTextContent('déjà utilisé par un autre compte');
  });
});
