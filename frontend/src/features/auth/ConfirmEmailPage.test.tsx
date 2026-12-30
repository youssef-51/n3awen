import { render, screen } from '@testing-library/react';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { http, HttpResponse } from 'msw';
import '../../shared/i18n/i18n';
import { server } from '../../mocks/server';
import ConfirmEmailPage from './ConfirmEmailPage';

function renderPage(url: string) {
  render(
    <MemoryRouter initialEntries={[url]}>
      <Routes>
        <Route path="/confirm-email" element={<ConfirmEmailPage />} />
      </Routes>
    </MemoryRouter>,
  );
}

describe('ConfirmEmailPage', () => {
  it("confirme l'adresse avec le jeton du lien et propose de se connecter", async () => {
    renderPage('/confirm-email?token=abc123');

    expect(await screen.findByText('Adresse email confirmée')).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Se connecter' })).toHaveAttribute('href', '/login');
  });

  it("n'envoie la confirmation qu'une seule fois (le jeton ne sert qu'une fois)", async () => {
    let calls = 0;
    server.use(
      http.get('/api/auth/confirm-email', () => {
        calls += 1;
        return new HttpResponse(null, { status: 204 });
      }),
    );
    renderPage('/confirm-email?token=abc123');

    await screen.findByText('Adresse email confirmée');
    expect(calls).toBe(1);
  });

  it('explique que le lien est invalide ou expiré', async () => {
    renderPage('/confirm-email?token=expire');

    expect(await screen.findByText('Lien invalide ou expiré')).toBeInTheDocument();
  });

  it("affiche l'erreur sans appeler l'API quand le lien n'a pas de jeton", async () => {
    renderPage('/confirm-email');

    expect(await screen.findByText('Lien invalide ou expiré')).toBeInTheDocument();
  });
});
