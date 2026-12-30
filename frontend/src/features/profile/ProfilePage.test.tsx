import { render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { AxiosError, type AxiosResponse } from 'axios';
import { MemoryRouter } from 'react-router-dom';
import { http, HttpResponse } from 'msw';
import i18n, { setLanguage } from '../../shared/i18n/i18n';
import ProfilePage from './ProfilePage';
import { server } from '../../mocks/server';
import * as profileApi from '../../shared/api/profile';
import { useSession } from '../../shared/auth/session';
import { accountDeleted } from '../../mocks/handlers';

// jsdom + XHR ne savent pas envoyer un FormData à travers msw : l'envoi du fichier est simulé ici,
// le reste (lecture et modification du profil) passe par le vrai client HTTP.
vi.mock('../../shared/api/profile', async (importOriginal) => ({
  ...(await importOriginal<typeof import('../../shared/api/profile')>()),
  uploadProfilePhoto: vi.fn(),
}));
const uploadMock = vi.mocked(profileApi.uploadProfilePhoto);

function renderPage() {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  render(
    <MemoryRouter initialEntries={['/profile']}>
      <QueryClientProvider client={client}>
        <ProfilePage />
      </QueryClientProvider>
    </MemoryRouter>,
  );
}

const profileJson = (overrides: Record<string, unknown> = {}) => ({
  id: 'u1',
  type: 'DONOR',
  status: 'ACTIVE',
  name: 'Restaurant Al Baraka',
  email: 'baraka@demo.ma',
  phone: '+212611111111',
  quartier: 'Guéliz',
  address: '12 rue',
  points: 120,
  locale: 'fr',
  geolocationConsent: false,
  badges: [],
  ...overrides,
});

/** Enregistre le corps du prochain PATCH /api/users/me et répond avec ce profil. */
function capturePatch(reply: Record<string, unknown>) {
  const sent: { body: Record<string, unknown> | null } = { body: null };
  server.use(
    http.patch('/api/users/me', async ({ request }) => {
      sent.body = (await request.json()) as Record<string, unknown>;
      return HttpResponse.json(profileJson(reply));
    }),
  );
  return sent;
}

beforeEach(() => {
  useSession.setState({ role: 'DONOR', accessToken: 't', refreshToken: null });
  uploadMock.mockReset();
});
afterEach(() => {
  useSession.setState({ role: null, accessToken: null, refreshToken: null });
  setLanguage('fr');
});

describe('ProfilePage', () => {
  it('affiche les informations, les points et les badges, et l’email en lecture seule', async () => {
    renderPage();

    expect(await screen.findByRole('heading', { name: 'Mon profil' })).toBeInTheDocument();
    expect(screen.getByLabelText('Nom')).toHaveValue('Restaurant Al Baraka');
    expect(screen.getByLabelText('Téléphone')).toHaveValue('+212611111111');
    expect(screen.getByText('baraka@demo.ma')).toBeInTheDocument();
    expect(screen.getByText('Donateur')).toBeInTheDocument();
    expect(screen.getByText('120')).toBeInTheDocument();
    expect(screen.getByText('Héros Anti-Gaspillage')).toBeInTheDocument();
    expect(screen.getByText('obtenu le 3 déc. 2026')).toBeInTheDocument(); // date d'obtention du badge
    expect(screen.queryByRole('textbox', { name: /email/i })).not.toBeInTheDocument();
    expect(screen.getByText(/ne peuvent pas être modifiés/)).toBeInTheDocument();
  });

  it("affiche chaque badge avec sa date d'obtention, dans l'ordre du serveur", async () => {
    server.use(
      http.get('/api/users/me', () =>
        HttpResponse.json(
          profileJson({
            badges: ['HERO', 'LEGEND'],
            earnedBadges: [
              {
                code: 'HERO',
                name: 'Héros Anti-Gaspillage',
                thresholdKg: 100,
                earnedAt: '2026-12-03T10:00:00Z',
              },
              {
                code: 'LEGEND',
                name: 'Légende',
                thresholdKg: 500,
                earnedAt: '2026-12-08T10:00:00Z',
              },
            ],
          }),
        ),
      ),
    );
    renderPage();

    expect(await screen.findByText('Héros Anti-Gaspillage')).toBeInTheDocument();
    expect(screen.getByText('Légende')).toBeInTheDocument();
    expect(screen.getByText('obtenu le 3 déc. 2026')).toBeInTheDocument();
    expect(screen.getByText('obtenu le 8 déc. 2026')).toBeInTheDocument();
  });

  it("sans badge, affiche un message d'attente", async () => {
    server.use(
      http.get('/api/users/me', () =>
        HttpResponse.json(profileJson({ badges: [], earnedBadges: [] })),
      ),
    );
    renderPage();

    expect(await screen.findByText("Aucun badge pour l'instant.")).toBeInTheDocument();
  });

  it('enregistre un nouveau nom et un nouveau téléphone', async () => {
    renderPage();
    const user = userEvent.setup();
    const name = await screen.findByLabelText('Nom');

    await user.clear(name);
    await user.type(name, 'Restaurant Atlas');
    await user.clear(screen.getByLabelText('Téléphone'));
    await user.type(screen.getByLabelText('Téléphone'), '+212622222222');
    await user.click(screen.getByRole('button', { name: 'Enregistrer' }));

    expect(await screen.findByRole('status')).toHaveTextContent('Profil enregistré.');
    await waitFor(() => expect(screen.getByLabelText('Nom')).toHaveValue('Restaurant Atlas'));
    expect(screen.getByLabelText('Téléphone')).toHaveValue('+212622222222');
  });

  it('montre la catégorie du donateur et enregistre son changement', async () => {
    renderPage();
    const user = userEvent.setup();
    const select = await screen.findByLabelText('Vous êtes');
    expect(select).toHaveValue('RESTAURANT');

    await user.selectOptions(select, 'BOULANGERIE');
    await user.click(screen.getByRole('button', { name: 'Enregistrer' }));

    expect(await screen.findByRole('status')).toHaveTextContent('Profil enregistré.');
    await waitFor(() => expect(screen.getByLabelText('Vous êtes')).toHaveValue('BOULANGERIE'));
  });

  it('propose le quartier dans une liste déroulante, avec celui du compte déjà choisi', async () => {
    renderPage();

    const select = await screen.findByLabelText('Quartier');
    expect(select.tagName).toBe('SELECT');
    await waitFor(() => expect(select).toHaveValue('Guéliz'));
    const options = within(select)
      .getAllByRole('option')
      .map((o) => o.textContent);
    expect(options.slice(0, 7)).toEqual([
      'Non précisé',
      'Guéliz',
      'Médina',
      'Daoudiate',
      'Massira',
      'Sidi Youssef Ben Ali',
      'Agdal',
    ]);
  });

  it('enregistre le quartier choisi dans la liste', async () => {
    const sent = capturePatch({ quartier: 'Médina' });
    renderPage();
    const user = userEvent.setup();

    await user.selectOptions(await screen.findByLabelText('Quartier'), 'Médina');
    await user.click(screen.getByRole('button', { name: 'Enregistrer' }));

    await screen.findByRole('status');
    expect(sent.body?.quartier).toBe('Médina');
  });

  it('garde visible l’ancien quartier saisi librement, sans l’effacer', async () => {
    server.use(
      http.get('/api/users/me', () =>
        HttpResponse.json(profileJson({ quartier: 'Hay Mohammadi' })),
      ),
    );
    renderPage();

    const select = await screen.findByLabelText('Quartier');
    await waitFor(() => expect(select).toHaveValue('Hay Mohammadi'));
    expect(within(select).getByRole('option', { name: 'Hay Mohammadi' })).toBeInTheDocument();
  });

  it('envoie une chaîne vide pour effacer un champ, sans jamais envoyer email ni type', async () => {
    const sent = capturePatch({ quartier: null });
    renderPage();
    const user = userEvent.setup();
    await user.selectOptions(await screen.findByLabelText('Quartier'), '');

    await user.click(screen.getByRole('button', { name: 'Enregistrer' }));

    await screen.findByRole('status');
    expect(sent.body?.quartier).toBe('');
    expect(sent.body).toMatchObject({
      name: 'Restaurant Al Baraka',
      locale: 'fr',
      geolocationConsent: false,
    });
    expect(sent.body).not.toHaveProperty('email');
    expect(sent.body).not.toHaveProperty('type');
    await waitFor(() => expect(screen.getByLabelText('Quartier')).toHaveValue(''));
  });

  it('refuse un téléphone invalide sans appeler le serveur', async () => {
    let calls = 0;
    server.use(
      http.patch('/api/users/me', () => {
        calls += 1;
        return HttpResponse.json({});
      }),
    );
    renderPage();
    const user = userEvent.setup();
    const phone = await screen.findByLabelText('Téléphone');

    await user.clear(phone);
    await user.type(phone, '12ab');
    await user.click(screen.getByRole('button', { name: 'Enregistrer' }));

    expect(await screen.findByText(/Numéro de téléphone invalide/)).toBeInTheDocument();
    expect(calls).toBe(0);
  });

  it('refuse un nom vide', async () => {
    renderPage();
    const user = userEvent.setup();

    await user.clear(await screen.findByLabelText('Nom'));
    await user.click(screen.getByRole('button', { name: 'Enregistrer' }));

    expect(await screen.findByText('Ce champ est obligatoire.')).toBeInTheDocument();
  });

  it('applique la langue choisie tout de suite, avec le sens d’écriture de droite à gauche', async () => {
    renderPage();
    const user = userEvent.setup();
    await screen.findByLabelText('Nom');

    await user.click(screen.getByLabelText('العربية'));
    await user.click(screen.getByRole('button', { name: 'Enregistrer' }));

    await waitFor(() => expect(document.documentElement.dir).toBe('rtl'));
    expect(document.documentElement.lang).toBe('ar');
    expect(i18n.language).toBe('ar');
  });

  describe('consentement de géolocalisation (loi 09-08)', () => {
    it('est décoché par défaut, expliqué, puis envoyé quand on le coche', async () => {
      const sent = capturePatch({ geolocationConsent: true });
      renderPage();
      const user = userEvent.setup();
      const consent = await screen.findByLabelText(/J'autorise N3awen à utiliser la position/);
      expect(consent).not.toBeChecked();
      expect(screen.getByText(/distinct des conditions d'utilisation/)).toBeInTheDocument();

      await user.click(consent);
      await user.click(screen.getByRole('button', { name: 'Enregistrer' }));

      await screen.findByRole('status');
      expect(sent.body?.geolocationConsent).toBe(true);
    });

    it('reste coché après rechargement du profil et peut être retiré', async () => {
      renderPage();
      const user = userEvent.setup();
      const consent = await screen.findByLabelText(/J'autorise N3awen/);

      await user.click(consent);
      await user.click(screen.getByRole('button', { name: 'Enregistrer' }));
      await screen.findByRole('status');
      await waitFor(() => expect(screen.getByLabelText(/J'autorise N3awen/)).toBeChecked());

      await user.click(screen.getByLabelText(/J'autorise N3awen/));
      await user.click(screen.getByRole('button', { name: 'Enregistrer' }));
      await waitFor(() => expect(screen.getByLabelText(/J'autorise N3awen/)).not.toBeChecked());
    });
  });

  describe('photo de profil', () => {
    it('envoie la photo, joint sa clé au profil puis l’affiche', async () => {
      uploadMock.mockResolvedValue({ photoKey: 'photos/u/p.jpg', photoUrl: '/api/photos/u/p.jpg' });
      renderPage();
      const user = userEvent.setup();
      await screen.findByLabelText('Nom');
      const file = new File(['x'], 'moi.png', { type: 'image/png' });

      await user.upload(screen.getByLabelText('Photo de profil'), file);

      expect(await screen.findByAltText('Votre photo de profil')).toHaveAttribute(
        'src',
        '/api/photos/u/p.jpg',
      );
      expect(uploadMock).toHaveBeenCalledWith(file);
      expect(screen.getByRole('status')).toHaveTextContent('Photo enregistrée.');
    });

    it('permet de retirer la photo', async () => {
      uploadMock.mockResolvedValue({ photoKey: 'photos/u/p.jpg', photoUrl: '/api/photos/u/p.jpg' });
      renderPage();
      const user = userEvent.setup();
      await screen.findByLabelText('Nom');
      await user.upload(
        screen.getByLabelText('Photo de profil'),
        new File(['x'], 'moi.png', { type: 'image/png' }),
      );
      await screen.findByAltText('Votre photo de profil');

      await user.click(screen.getByRole('button', { name: 'Retirer la photo' }));

      await waitFor(() =>
        expect(screen.queryByAltText('Votre photo de profil')).not.toBeInTheDocument(),
      );
    });

    it('refuse un autre format sans rien envoyer', async () => {
      renderPage();
      const user = userEvent.setup({ applyAccept: false });
      await screen.findByLabelText('Nom');

      await user.upload(
        screen.getByLabelText('Photo de profil'),
        new File(['%PDF'], 'cv.pdf', { type: 'application/pdf' }),
      );

      expect(
        await screen.findByText('La photo doit être au format JPG, PNG ou WebP.'),
      ).toBeInTheDocument();
      expect(uploadMock).not.toHaveBeenCalled();
    });

    it('refuse une photo de plus de 5 Mo', async () => {
      renderPage();
      const user = userEvent.setup();
      await screen.findByLabelText('Nom');

      await user.upload(
        screen.getByLabelText('Photo de profil'),
        new File([new Uint8Array(5 * 1024 * 1024 + 1)], 'grosse.jpg', { type: 'image/jpeg' }),
      );

      expect(await screen.findByText('La photo ne doit pas dépasser 5 Mo.')).toBeInTheDocument();
      expect(uploadMock).not.toHaveBeenCalled();
    });

    it('affiche l’erreur du serveur quand la photo est illisible', async () => {
      uploadMock.mockRejectedValue(
        new AxiosError('Bad Request', '400', undefined, undefined, {
          status: 400,
          data: { code: 'INVALID_IMAGE', message: 'Image illisible', status: 400 },
        } as AxiosResponse),
      );
      renderPage();
      const user = userEvent.setup();
      await screen.findByLabelText('Nom');

      await user.upload(
        screen.getByLabelText('Photo de profil'),
        new File(['x'], 'cassee.jpg', { type: 'image/jpeg' }),
      );

      expect(await screen.findByRole('alert')).toHaveTextContent(/n'est pas lisible/);
    });
  });

  it('affiche un message si le profil ne se charge pas', async () => {
    server.use(http.get('/api/users/me', () => HttpResponse.json({}, { status: 500 })));
    renderPage();

    expect(await screen.findByRole('alert')).toHaveTextContent(
      'Impossible de charger votre profil',
    );
  });

  it('renvoie vers la connexion quand personne n’est connecté', () => {
    useSession.setState({ role: null, accessToken: null });
    renderPage();

    expect(screen.queryByRole('heading')).not.toBeInTheDocument();
  });

  describe('suppression du compte (US-06)', () => {
    it('demande une confirmation, puis supprime le compte et ferme la session', async () => {
      renderPage();
      const user = userEvent.setup();
      await screen.findByLabelText('Nom');

      await user.click(screen.getByRole('button', { name: 'Supprimer mon compte' }));
      expect(screen.getByRole('alert')).toHaveTextContent('Confirmer la suppression');
      expect(accountDeleted).toBe(false); // rien n'est supprimé avant la confirmation

      await user.click(screen.getByRole('button', { name: 'Oui, supprimer définitivement' }));

      await waitFor(() => expect(accountDeleted).toBe(true));
      await waitFor(() => expect(useSession.getState().role).toBeNull());
      expect(useSession.getState().accessToken).toBeNull();
    });

    it('permet d’annuler sans rien supprimer', async () => {
      renderPage();
      const user = userEvent.setup();
      await screen.findByLabelText('Nom');

      await user.click(screen.getByRole('button', { name: 'Supprimer mon compte' }));
      await user.click(screen.getByRole('button', { name: 'Annuler' }));

      expect(screen.queryByRole('alert')).not.toBeInTheDocument();
      expect(screen.getByRole('button', { name: 'Supprimer mon compte' })).toBeInTheDocument();
      expect(accountDeleted).toBe(false);
      expect(useSession.getState().role).toBe('DONOR');
    });

    it('garde la session et affiche l’erreur si le serveur refuse', async () => {
      server.use(
        http.delete('/api/users/me', () =>
          HttpResponse.json({ status: 403, code: 'ACCOUNT_NOT_ACTIVE' }, { status: 403 }),
        ),
      );
      renderPage();
      const user = userEvent.setup();
      await screen.findByLabelText('Nom');

      await user.click(screen.getByRole('button', { name: 'Supprimer mon compte' }));
      await user.click(screen.getByRole('button', { name: 'Oui, supprimer définitivement' }));

      expect(await screen.findByText("Votre compte n'est pas actif.")).toBeInTheDocument();
      expect(useSession.getState().role).toBe('DONOR');
    });

    it('n’est pas proposée à un administrateur', async () => {
      server.use(
        http.get('/api/users/me', () => HttpResponse.json(profileJson({ type: 'ADMIN' }))),
      );
      renderPage();
      await screen.findByLabelText('Nom');

      expect(
        screen.queryByRole('button', { name: 'Supprimer mon compte' }),
      ).not.toBeInTheDocument();
    });
  });
});
