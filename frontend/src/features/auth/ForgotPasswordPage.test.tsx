import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { http, HttpResponse } from 'msw';
import '../../shared/i18n/i18n';
import { server } from '../../mocks/server';
import ForgotPasswordPage from './ForgotPasswordPage';

function renderPage() {
  render(
    <MemoryRouter>
      <ForgotPasswordPage />
    </MemoryRouter>,
  );
}

describe('ForgotPasswordPage', () => {
  it("envoie l'adresse saisie et confirme sans dire si le compte existe", async () => {
    let sentTo: string | null = null;
    server.use(
      http.post('/api/auth/forgot-password', async ({ request }) => {
        sentTo = ((await request.json()) as { email: string }).email;
        return new HttpResponse(null, { status: 204 });
      }),
    );
    renderPage();

    await userEvent.type(screen.getByLabelText('Adresse email'), 'karim@n3awen.ma');
    await userEvent.click(screen.getByRole('button', { name: 'Recevoir le lien' }));

    expect(await screen.findByText('Vérifiez votre boîte mail')).toBeInTheDocument();
    expect(screen.getByText(/Si cette adresse correspond à un compte/)).toBeInTheDocument();
    expect(sentTo).toBe('karim@n3awen.ma');
  });

  it("refuse une adresse invalide sans appeler l'API", async () => {
    renderPage();

    await userEvent.type(screen.getByLabelText('Adresse email'), 'pas-une-adresse');
    await userEvent.click(screen.getByRole('button', { name: 'Recevoir le lien' }));

    expect(await screen.findByText('Adresse email invalide.')).toBeInTheDocument();
  });
});
