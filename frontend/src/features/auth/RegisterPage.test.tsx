import { act, render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { MemoryRouter } from 'react-router-dom';
import { http, HttpResponse } from 'msw';
import i18n from '../../shared/i18n/i18n';
import RegisterPage from './RegisterPage';
import { server } from '../../mocks/server';

function renderPage() {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  render(
    <MemoryRouter initialEntries={['/register']}>
      <QueryClientProvider client={client}>
        <RegisterPage />
      </QueryClientProvider>
    </MemoryRouter>,
  );
}

/** Enregistre le corps de la prochaine inscription. */
function captureRegistration() {
  const sent: { body: Record<string, unknown> | null } = { body: null };
  server.use(
    http.post('/api/auth/register', async ({ request }) => {
      sent.body = (await request.json()) as Record<string, unknown>;
      return HttpResponse.json({ id: 'u1', status: 'ACTIVE', message: 'ok' }, { status: 201 });
    }),
  );
  return sent;
}

async function fillIdentity(user: ReturnType<typeof userEvent.setup>) {
  await user.type(screen.getByLabelText('Nom'), 'Boulangerie Atlas');
  await user.type(screen.getByLabelText('Adresse email'), 'atlas@demo.ma');
  await user.type(screen.getByLabelText('Mot de passe'), 'motdepasse1');
  await user.selectOptions(screen.getByLabelText('Vous êtes'), 'BOULANGERIE');
}

describe('RegisterPage : quartier', () => {
  it('propose le quartier dans une liste déroulante qui commence par les quartiers pilotes', async () => {
    renderPage();

    const select = await screen.findByLabelText('Quartier');
    expect(select.tagName).toBe('SELECT');
    expect(select).toHaveValue('');
    const options = within(select)
      .getAllByRole('option')
      .map((o) => o.textContent);
    expect(options.slice(0, 6)).toEqual([
      'Non précisé',
      'Guéliz',
      'Médina',
      'Daoudiate',
      'Massira',
      'Sidi Youssef Ben Ali',
    ]);
  });

  it('envoie le quartier choisi avec l’inscription', async () => {
    const sent = captureRegistration();
    renderPage();
    const user = userEvent.setup();
    await user.selectOptions(await screen.findByLabelText('Quartier'), 'Daoudiate');
    await fillIdentity(user);

    await user.click(screen.getByRole('button', { name: 'Créer un compte' }));

    await waitFor(() => expect(sent.body).not.toBeNull());
    expect(sent.body?.quartier).toBe('Daoudiate');
  });

  it('reste facultatif : sans choix, l’inscription part sans quartier', async () => {
    const sent = captureRegistration();
    renderPage();
    const user = userEvent.setup();
    await screen.findByLabelText('Quartier');
    await fillIdentity(user);

    await user.click(screen.getByRole('button', { name: 'Créer un compte' }));

    await waitFor(() => expect(sent.body).not.toBeNull());
    expect(sent.body?.quartier ?? '').toBe('');
  });

  it('affiche les quartiers en arabe quand la langue change, en envoyant toujours le nom officiel', async () => {
    const sent = captureRegistration();
    renderPage();
    const user = userEvent.setup();
    await screen.findByLabelText('Quartier');

    await act(() => i18n.changeLanguage('ar'));
    try {
      const select = await screen.findByLabelText('الحي');
      expect(within(select).getByRole('option', { name: 'جيليز' })).toBeInTheDocument();
      expect(within(select).getByRole('option', { name: 'المدينة' })).toBeInTheDocument();
      expect(within(select).queryByRole('option', { name: 'Guéliz' })).not.toBeInTheDocument();

      await user.selectOptions(screen.getByLabelText('أنتم'), 'BOULANGERIE');
      await user.selectOptions(select, 'جيليز');
      await user.type(screen.getAllByRole('textbox')[0], 'مخبزة الأطلس');
      await user.type(screen.getByRole('textbox', { name: /email|البريد/i }), 'atlas@demo.ma');
      await user.type(
        document.querySelector('input[type="password"]') as HTMLElement,
        'motdepasse1',
      );
      await user.click(screen.getByRole('button', { name: /إنشاء حساب/ }));

      await waitFor(() => expect(sent.body).not.toBeNull());
      expect(sent.body?.quartier).toBe('Guéliz'); // le serveur reçoit le nom officiel, jamais la traduction
    } finally {
      await act(() => i18n.changeLanguage('fr'));
    }
  });
});

describe('RegisterPage : catégorie du donateur (US-01)', () => {
  it('propose les catégories du CDC, avec un choix à faire', async () => {
    renderPage();

    const select = await screen.findByLabelText('Vous êtes');
    expect(select).toHaveValue('');
    expect(
      within(select)
        .getAllByRole('option')
        .map((o) => o.textContent),
    ).toEqual([
      'Choisir…',
      'Restaurant',
      'Boulangerie',
      'Traiteur',
      'Supermarché',
      'Hôtel',
      'Autre',
    ]);
  });

  it('exige un choix : sans catégorie, rien n’est envoyé', async () => {
    const sent = captureRegistration();
    renderPage();
    const user = userEvent.setup();
    await user.type(await screen.findByLabelText('Nom'), 'Hôtel Atlas');
    await user.type(screen.getByLabelText('Adresse email'), 'atlas@demo.ma');
    await user.type(screen.getByLabelText('Mot de passe'), 'motdepasse1');

    await user.click(screen.getByRole('button', { name: 'Créer un compte' }));

    expect(await screen.findByRole('alert')).toHaveTextContent('Ce champ est obligatoire');
    expect(sent.body).toBeNull();
  });

  it('envoie la catégorie choisie', async () => {
    const sent = captureRegistration();
    renderPage();
    const user = userEvent.setup();
    await screen.findByLabelText('Vous êtes');
    await fillIdentity(user);
    await user.selectOptions(screen.getByLabelText('Vous êtes'), 'HOTEL');

    await user.click(screen.getByRole('button', { name: 'Créer un compte' }));

    await waitFor(() => expect(sent.body).not.toBeNull());
    expect(sent.body?.donorCategory).toBe('HOTEL');
  });

  it('ne la demande pas à une association et ne l’envoie pas', async () => {
    const sent = captureRegistration();
    renderPage();
    const user = userEvent.setup();
    await user.selectOptions(await screen.findByLabelText('Type de compte'), 'ASSOCIATION');

    expect(screen.queryByLabelText('Vous êtes')).not.toBeInTheDocument();
    await user.type(screen.getByLabelText('Nom'), 'Association Amal');
    await user.type(screen.getByLabelText('Adresse email'), 'amal@demo.ma');
    await user.type(screen.getByLabelText('Mot de passe'), 'motdepasse1');
    await user.type(screen.getByLabelText(/Nom légal/), 'Association Amal');
    await user.type(screen.getByLabelText(/Numéro d'enregistrement/), 'RC-123');
    await user.click(screen.getByRole('button', { name: 'Créer un compte' }));

    await waitFor(() => expect(sent.body).not.toBeNull());
    expect(sent.body).not.toHaveProperty('donorCategory');
  });
});
