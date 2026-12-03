import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import '../../shared/i18n/i18n';
import PostDonationPage from './PostDonationPage';

function future() {
  const d = new Date(Date.now() + 3 * 3600_000);
  d.setMinutes(d.getMinutes() - d.getTimezoneOffset());
  return d.toISOString().slice(0, 16);
}

describe('PostDonationPage', () => {
  it('exige la certification d’hygiène', async () => {
    render(<PostDonationPage />);
    await userEvent.type(screen.getByLabelText('Titre'), 'Couscous');
    await userEvent.type(screen.getByLabelText(/Quantité/), '20');
    await userEvent.type(screen.getByLabelText('À récupérer avant'), future());
    await userEvent.click(screen.getByRole('button', { name: 'Publier le don' }));

    expect(await screen.findByText('La certification est obligatoire.')).toBeInTheDocument();
  });

  it('publie un don valide', async () => {
    render(<PostDonationPage />);
    await userEvent.type(screen.getByLabelText('Titre'), 'Couscous');
    await userEvent.type(screen.getByLabelText(/Quantité/), '20');
    await userEvent.type(screen.getByLabelText('À récupérer avant'), future());
    await userEvent.click(screen.getByRole('checkbox'));
    await userEvent.click(screen.getByRole('button', { name: 'Publier le don' }));

    expect(await screen.findByRole('status')).toHaveTextContent('Don publié');
  });
});
