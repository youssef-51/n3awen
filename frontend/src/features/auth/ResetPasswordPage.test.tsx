import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { http, HttpResponse } from 'msw';
import '../../shared/i18n/i18n';
import { server } from '../../mocks/server';
import ResetPasswordPage from './ResetPasswordPage';

function renderPage(url: string) {
  render(
    <MemoryRouter initialEntries={[url]}>
      <Routes>
        <Route path="/reset-password" element={<ResetPasswordPage />} />
      </Routes>
    </MemoryRouter>,
  );
}

async function fill(password: string, confirm: string) {
  await userEvent.type(screen.getByLabelText('Nouveau mot de passe'), password);
  await userEvent.type(screen.getByLabelText('Confirmer le mot de passe'), confirm);
  await userEvent.click(screen.getByRole('button', { name: 'Enregistrer le mot de passe' }));
}

describe('ResetPasswordPage', () => {
  it('enregistre le nouveau mot de passe avec le jeton du lien', async () => {
    let body: { token: string; newPassword: string } | null = null;
    server.use(
      http.post('/api/auth/reset-password', async ({ request }) => {
        body = (await request.json()) as { token: string; newPassword: string };
        return new HttpResponse(null, { status: 204 });
      }),
    );
    renderPage('/reset-password?token=abc123');

    await fill('nouveau-mdp-2', 'nouveau-mdp-2');

    expect(await screen.findByText('Mot de passe modifié')).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Se connecter' })).toHaveAttribute('href', '/login');
    expect(body).toEqual({ token: 'abc123', newPassword: 'nouveau-mdp-2' });
  });

  it('refuse deux mots de passe différents sans appeler le serveur', async () => {
    let calls = 0;
    server.use(
      http.post('/api/auth/reset-password', () => {
        calls += 1;
        return new HttpResponse(null, { status: 204 });
      }),
    );
    renderPage('/reset-password?token=abc123');

    await fill('nouveau-mdp-2', 'autre-mdp-3');

    expect(
      await screen.findByText('Les deux mots de passe ne sont pas identiques.'),
    ).toBeInTheDocument();
    expect(calls).toBe(0);
  });

  it('refuse un mot de passe trop court', async () => {
    renderPage('/reset-password?token=abc123');

    await fill('court', 'court');

    expect(await screen.findByText('8 à 72 caractères.')).toBeInTheDocument();
  });

  it('explique que le lien est expiré et propose de redemander un lien', async () => {
    renderPage('/reset-password?token=expire');

    await fill('nouveau-mdp-2', 'nouveau-mdp-2');

    expect(await screen.findByRole('alert')).toHaveTextContent("Ce lien n'est plus valable");
    expect(screen.getByRole('link', { name: 'Demander un nouveau lien' })).toHaveAttribute(
      'href',
      '/forgot-password',
    );
  });

  it("affiche l'erreur quand le lien n'a pas de jeton", () => {
    renderPage('/reset-password');

    expect(screen.getByText('Lien invalide ou expiré')).toBeInTheDocument();
  });
});
