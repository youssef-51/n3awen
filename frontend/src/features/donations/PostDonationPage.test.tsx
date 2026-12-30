import { render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import '../../shared/i18n/i18n';
import { AxiosError, type AxiosResponse } from 'axios';
import { http, HttpResponse } from 'msw';
import PostDonationPage from './PostDonationPage';
import { server } from '../../mocks/server';
import { lastCreateDonationBody } from '../../mocks/handlers';
import * as donationsApi from '../../shared/api/donations';

// jsdom + XHR ne savent pas envoyer un FormData à travers msw : l'envoi du fichier est simulé ici,
// le reste (création du don) passe par le vrai client HTTP.
vi.mock('../../shared/api/donations', async (importOriginal) => ({
  ...(await importOriginal<typeof import('../../shared/api/donations')>()),
  uploadDonationPhoto: vi.fn(),
}));
const uploadMock = vi.mocked(donationsApi.uploadDonationPhoto);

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

  describe('type de don (US-05)', () => {
    it('propose les cinq types, Plat étant choisi par défaut', () => {
      render(<PostDonationPage />);

      const group = screen.getByRole('group', { name: 'Type de don' });
      const radios = within(group).getAllByRole('radio');
      expect(radios.map((r) => (r as HTMLInputElement).value)).toEqual([
        'PLAT',
        'PAIN',
        'FRUIT',
        'PACK',
        'AUTRE',
      ]);
      expect(within(group).getByRole('radio', { name: 'Plat' })).toBeChecked();
    });

    it('envoie le type choisi à la création', async () => {
      render(<PostDonationPage />);
      await userEvent.type(screen.getByLabelText('Titre'), '20 baguettes');
      await userEvent.type(screen.getByLabelText(/Quantité/), '20');
      await userEvent.type(screen.getByLabelText('À récupérer avant'), future());
      await userEvent.click(screen.getByRole('radio', { name: 'Pain' }));
      await userEvent.click(screen.getByRole('checkbox'));
      await userEvent.click(screen.getByRole('button', { name: 'Publier le don' }));

      await screen.findByRole('status');
      expect(lastCreateDonationBody).toMatchObject({ type: 'PAIN' });
    });
  });

  async function fillValidForm() {
    await userEvent.type(screen.getByLabelText('Titre'), 'Couscous');
    await userEvent.type(screen.getByLabelText(/Quantité/), '20');
    await userEvent.type(screen.getByLabelText('À récupérer avant'), future());
    await userEvent.click(screen.getByRole('checkbox'));
  }

  describe('conservation et allergènes (US-09)', () => {
    it('garde les options repliées : 3 champs obligatoires et rien d’autre à l’ouverture', () => {
      render(<PostDonationPage />);

      expect(
        screen.getByRole('button', { name: /Ajouter la conservation et les allergènes/ }),
      ).toHaveAttribute('aria-expanded', 'false');
      expect(screen.queryByRole('radio', { name: 'Au chaud' })).not.toBeInTheDocument();
      expect(screen.queryByText('Gluten')).not.toBeInTheDocument();
    });

    it('envoie la conservation et les allergènes cochés', async () => {
      render(<PostDonationPage />);
      await fillValidForm();
      await userEvent.click(
        screen.getByRole('button', { name: /Ajouter la conservation et les allergènes/ }),
      );
      await userEvent.click(screen.getByRole('radio', { name: 'Au chaud' }));
      await userEvent.click(screen.getByRole('checkbox', { name: 'Gluten' }));
      await userEvent.click(screen.getByRole('checkbox', { name: 'Lait' }));
      await userEvent.click(screen.getByRole('button', { name: 'Publier le don' }));

      expect(await screen.findByRole('status')).toHaveTextContent('Don publié');
      expect(lastCreateDonationBody).toMatchObject({
        storage: 'CHAUD',
        allergens: ['GLUTEN', 'LAIT'],
      });
    });

    it('n’envoie ni conservation ni allergènes quand rien n’est choisi', async () => {
      render(<PostDonationPage />);
      await fillValidForm();
      await userEvent.click(screen.getByRole('button', { name: 'Publier le don' }));

      expect(await screen.findByRole('status')).toHaveTextContent('Don publié');
      expect(lastCreateDonationBody).not.toHaveProperty('storage');
      expect(lastCreateDonationBody).not.toHaveProperty('allergens');
    });

    it('permet de décocher un allergène et de renoncer à la conservation', async () => {
      render(<PostDonationPage />);
      await fillValidForm();
      await userEvent.click(
        screen.getByRole('button', { name: /Ajouter la conservation et les allergènes/ }),
      );
      await userEvent.click(screen.getByRole('radio', { name: 'Au frais' }));
      await userEvent.click(screen.getByRole('button', { name: 'Ne pas préciser' }));
      await userEvent.click(screen.getByRole('checkbox', { name: 'Soja' }));
      await userEvent.click(screen.getByRole('checkbox', { name: 'Soja' }));
      await userEvent.click(screen.getByRole('button', { name: 'Publier le don' }));

      expect(await screen.findByRole('status')).toHaveTextContent('Don publié');
      expect(lastCreateDonationBody).not.toHaveProperty('storage');
      expect(lastCreateDonationBody).not.toHaveProperty('allergens');
    });

    it('referme les options et vide les choix après la publication', async () => {
      render(<PostDonationPage />);
      await fillValidForm();
      await userEvent.click(
        screen.getByRole('button', { name: /Ajouter la conservation et les allergènes/ }),
      );
      await userEvent.click(screen.getByRole('checkbox', { name: 'Gluten' }));
      await userEvent.click(screen.getByRole('button', { name: 'Publier le don' }));
      await screen.findByRole('status');

      expect(screen.queryByRole('checkbox', { name: 'Gluten' })).not.toBeInTheDocument();
    });
  });

  describe('photo (US-08)', () => {
    beforeEach(() => {
      uploadMock.mockReset();
      // jsdom n'implémente pas URL.createObjectURL
      URL.createObjectURL = vi.fn(() => 'blob:preview');
      URL.revokeObjectURL = vi.fn();
    });

    it('rappelle de ne photographier que la nourriture', () => {
      render(<PostDonationPage />);

      expect(
        screen.getByText('Photographiez uniquement la nourriture, sans personnes.'),
      ).toBeInTheDocument();
    });

    it('envoie la photo puis joint sa clé au don', async () => {
      uploadMock.mockResolvedValue({ photoKey: 'photos/u/p.jpg', photoUrl: '/api/photos/u/p.jpg' });
      let created: Record<string, unknown> | null = null;
      server.use(
        http.post('/api/donations', async ({ request }) => {
          created = (await request.json()) as Record<string, unknown>;
          return HttpResponse.json({ id: 'd1' }, { status: 201 });
        }),
      );
      render(<PostDonationPage />);
      await fillValidForm();
      const file = new File(['x'], 'plat.png', { type: 'image/png' });
      await userEvent.upload(screen.getByLabelText('Photo du don (facultatif)'), file);
      expect(screen.getByAltText('Aperçu de la photo du don')).toBeInTheDocument();
      await userEvent.click(screen.getByRole('button', { name: 'Publier le don' }));

      expect(await screen.findByRole('status')).toHaveTextContent('Don publié');
      expect(uploadMock).toHaveBeenCalledWith(file);
      expect(created).toMatchObject({ title: 'Couscous', photoKey: 'photos/u/p.jpg' });
    });

    it('publie sans photo : aucun envoi et pas de photoKey', async () => {
      let created: Record<string, unknown> | null = null;
      server.use(
        http.post('/api/donations', async ({ request }) => {
          created = (await request.json()) as Record<string, unknown>;
          return HttpResponse.json({ id: 'd1' }, { status: 201 });
        }),
      );
      render(<PostDonationPage />);
      await fillValidForm();
      await userEvent.click(screen.getByRole('button', { name: 'Publier le don' }));

      expect(await screen.findByRole('status')).toHaveTextContent('Don publié');
      expect(uploadMock).not.toHaveBeenCalled();
      expect(created).not.toHaveProperty('photoKey');
    });

    it('refuse un fichier d’un autre format sans rien envoyer', async () => {
      render(<PostDonationPage />);

      // applyAccept: false : le navigateur filtrerait déjà, on teste la garde du code
      await userEvent
        .setup({ applyAccept: false })
        .upload(
          screen.getByLabelText('Photo du don (facultatif)'),
          new File(['%PDF'], 'menu.pdf', { type: 'application/pdf' }),
        );

      expect(
        await screen.findByText('La photo doit être au format JPG, PNG ou WebP.'),
      ).toBeInTheDocument();
      expect(screen.queryByAltText('Aperçu de la photo du don')).not.toBeInTheDocument();
    });

    it('refuse une photo de plus de 5 Mo', async () => {
      render(<PostDonationPage />);
      const big = new File([new Uint8Array(5 * 1024 * 1024 + 1)], 'grosse.jpg', {
        type: 'image/jpeg',
      });

      await userEvent.upload(screen.getByLabelText('Photo du don (facultatif)'), big);

      expect(await screen.findByText('La photo ne doit pas dépasser 5 Mo.')).toBeInTheDocument();
    });

    it('permet de retirer la photo choisie', async () => {
      render(<PostDonationPage />);
      await userEvent.upload(
        screen.getByLabelText('Photo du don (facultatif)'),
        new File(['x'], 'plat.jpg', { type: 'image/jpeg' }),
      );

      await userEvent.click(screen.getByRole('button', { name: 'Retirer la photo' }));

      expect(screen.queryByAltText('Aperçu de la photo du don')).not.toBeInTheDocument();
    });

    it('affiche l’erreur du serveur quand la photo est illisible et ne crée pas le don', async () => {
      uploadMock.mockRejectedValue(
        new AxiosError('Bad Request', '400', undefined, undefined, {
          status: 400,
          data: { code: 'INVALID_IMAGE', message: 'Image illisible', status: 400 },
        } as AxiosResponse),
      );
      let creations = 0;
      server.use(
        http.post('/api/donations', () => {
          creations += 1;
          return HttpResponse.json({ id: 'd1' }, { status: 201 });
        }),
      );
      render(<PostDonationPage />);
      await fillValidForm();
      await userEvent.upload(
        screen.getByLabelText('Photo du don (facultatif)'),
        new File(['x'], 'cassee.jpg', { type: 'image/jpeg' }),
      );
      await userEvent.click(screen.getByRole('button', { name: 'Publier le don' }));

      expect(await screen.findByRole('alert')).toHaveTextContent(/n'est pas lisible/);
      expect(creations).toBe(0);
    });
  });
});
