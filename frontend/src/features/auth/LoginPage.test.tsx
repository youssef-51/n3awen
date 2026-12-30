import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import '../../shared/i18n/i18n';
import { setLanguage } from '../../shared/i18n/i18n';
import LoginPage from './LoginPage';
import { useSession } from '../../shared/auth/session';
import { http, HttpResponse } from 'msw';
import { server } from '../../mocks/server';

function renderLogin() {
  render(
    <MemoryRouter initialEntries={['/login']}>
      <Routes>
        <Route path="/login" element={<LoginPage />} />
        <Route path="/donations/new" element={<p>page don</p>} />
      </Routes>
    </MemoryRouter>,
  );
}

describe('LoginPage', () => {
  beforeEach(() => useSession.getState().signOut());

  it('connecte un donateur et redirige vers « Poster un don »', async () => {
    renderLogin();
    await userEvent.type(screen.getByLabelText('Adresse email'), 'donateur@n3awen.ma');
    await userEvent.type(screen.getByLabelText('Mot de passe'), 'secret123');
    await userEvent.click(screen.getByRole('button', { name: 'Se connecter' }));

    await waitFor(() => expect(screen.getByText('page don')).toBeInTheDocument());
    expect(useSession.getState().role).toBe('DONOR');
  });

  it("retrouve la langue du profil à la connexion : un profil en arabe passe l'interface en arabe", async () => {
    server.use(
      http.get('/api/users/me', () =>
        HttpResponse.json({ id: 'u1', type: 'DONOR', status: 'ACTIVE', locale: 'ar' }),
      ),
    );
    try {
      renderLogin();
      await userEvent.type(screen.getByLabelText('Adresse email'), 'donateur@n3awen.ma');
      await userEvent.type(screen.getByLabelText('Mot de passe'), 'secret123');
      await userEvent.click(screen.getByRole('button', { name: 'Se connecter' }));

      await waitFor(() => expect(document.documentElement.dir).toBe('rtl'));
      expect(document.documentElement.lang).toBe('ar');
    } finally {
      setLanguage('fr');
    }
  });

  it('se connecte même si le profil ne répond pas (la langue reste inchangée)', async () => {
    server.use(http.get('/api/users/me', () => HttpResponse.json({}, { status: 500 })));
    renderLogin();
    await userEvent.type(screen.getByLabelText('Adresse email'), 'donateur@n3awen.ma');
    await userEvent.type(screen.getByLabelText('Mot de passe'), 'secret123');
    await userEvent.click(screen.getByRole('button', { name: 'Se connecter' }));

    await waitFor(() => expect(screen.getByText('page don')).toBeInTheDocument());
    expect(document.documentElement.dir).toBe('ltr');
  });

  it.each([
    ['ACCOUNT_SUSPENDED', "Votre compte est suspendu. Contactez l'équipe N3awen."],
    ['ACCOUNT_BANNED', 'Votre compte a été banni.'],
  ])('explique pourquoi un compte %s ne peut pas se connecter (401)', async (code, message) => {
    server.use(
      http.post('/api/auth/login', () => HttpResponse.json({ status: 401, code }, { status: 401 })),
    );
    renderLogin();
    await userEvent.type(screen.getByLabelText('Adresse email'), 'donateur@n3awen.ma');
    await userEvent.type(screen.getByLabelText('Mot de passe'), 'secret123');
    await userEvent.click(screen.getByRole('button', { name: 'Se connecter' }));

    expect(await screen.findByRole('alert')).toHaveTextContent(message);
    expect(useSession.getState().accessToken).toBeNull();
  });

  it('affiche une erreur si le mot de passe est faux', async () => {
    renderLogin();
    await userEvent.type(screen.getByLabelText('Adresse email'), 'donateur@n3awen.ma');
    await userEvent.type(screen.getByLabelText('Mot de passe'), 'faux');
    await userEvent.click(screen.getByRole('button', { name: 'Se connecter' }));

    expect(await screen.findByRole('alert')).toHaveTextContent('Email ou mot de passe incorrect.');
    expect(useSession.getState().accessToken).toBeNull();
  });

  it("refuse un email invalide sans appeler l'API", async () => {
    renderLogin();
    await userEvent.type(screen.getByLabelText('Adresse email'), 'pas-un-email');
    await userEvent.type(screen.getByLabelText('Mot de passe'), 'x');
    await userEvent.click(screen.getByRole('button', { name: 'Se connecter' }));

    expect(await screen.findByText('Adresse email invalide.')).toBeInTheDocument();
  });
});
