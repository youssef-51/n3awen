import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { MemoryRouter } from 'react-router-dom';
import { http, HttpResponse } from 'msw';
import '../../shared/i18n/i18n';
import MyDonationsPage from './MyDonationsPage';
import { toLocalInput } from './DonationActions';
import { server } from '../../mocks/server';
import { lastDisputeAnswer, lastUpdateDonationBody, mockQrToken } from '../../mocks/handlers';
import { openDispute } from '../../shared/api/disputes';

// La caméra n'existe pas dans jsdom : le scanner est remplacé par un bouton qui « lit » un QR choisi par le test.
let scannedText = '';
let cameraAvailable = true;
vi.mock('./QrScanner', () => ({
  QrScanner: ({
    onScan,
    onUnavailable,
  }: {
    onScan: (text: string) => void;
    onUnavailable: () => void;
  }) => (
    <button type="button" onClick={() => (cameraAvailable ? onScan(scannedText) : onUnavailable())}>
      caméra
    </button>
  ),
}));

const RESERVATION_ID = '00000000-0000-0000-0000-000000002001';

async function scan(text: string) {
  scannedText = text;
  const user = userEvent.setup();
  await user.click(
    await screen.findByRole('button', { name: "Scanner le QR code de l'association" }),
  );
  await user.click(screen.getByRole('button', { name: 'caméra' }));
}

function renderPage() {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  render(
    <MemoryRouter>
      <QueryClientProvider client={client}>
        <MyDonationsPage />
      </QueryClientProvider>
    </MemoryRouter>,
  );
}

async function typeCode(code: string) {
  const user = userEvent.setup();
  const input = await screen.findByLabelText('Code de collecte (6 chiffres)');
  await user.type(input, code);
  await user.click(screen.getByRole('button', { name: 'Confirmer la collecte' }));
}

describe('MyDonationsPage', () => {
  it('liste les dons et propose le code seulement pour le don réservé', async () => {
    renderPage();

    expect(
      await screen.findByRole('heading', { name: 'Couscous du restaurant' }),
    ).toBeInTheDocument();
    expect(screen.getByRole('heading', { name: 'Pain du jour' })).toBeInTheDocument();
    expect(screen.getByText('Réservé')).toBeInTheDocument();
    expect(screen.getByText(/Réservé par Association Al Amal/)).toBeInTheDocument();
    expect(screen.getAllByLabelText('Code de collecte (6 chiffres)')).toHaveLength(1);
  });

  it('refuse les caractères non numériques et garde le bouton désactivé tant qu’il manque des chiffres', async () => {
    renderPage();
    const user = userEvent.setup();
    const input = await screen.findByLabelText('Code de collecte (6 chiffres)');

    await user.type(input, '48a29');

    expect(input).toHaveValue('4829');
    expect(screen.getByRole('button', { name: 'Confirmer la collecte' })).toBeDisabled();
  });

  it('confirme la collecte avec le bon code et affiche le poids sauvé', async () => {
    renderPage();

    await typeCode('482915');

    expect(await screen.findByRole('status')).toHaveTextContent('Collecte confirmée : 10 kg');
    await waitFor(() => expect(screen.getByText('Récupéré')).toBeInTheDocument());
    expect(screen.queryByLabelText('Code de collecte (6 chiffres)')).not.toBeInTheDocument();
  });

  it('dit combien d’essais restent après un code faux', async () => {
    renderPage();

    await typeCode('000000');

    expect(await screen.findByText('Code incorrect. Il vous reste 4 essais.')).toBeInTheDocument();
  });

  it('bloque la saisie après 5 codes faux de suite', async () => {
    renderPage();

    for (let i = 0; i < 5; i += 1) {
      await typeCode('000000');
      await screen.findByText(/Code incorrect|Trop de codes faux/);
    }

    expect(
      await screen.findByText(/Trop de codes faux. Réessayez dans 5:0\d\./),
    ).toBeInTheDocument();
    expect(screen.getByLabelText('Code de collecte (6 chiffres)')).toBeDisabled();
    expect(screen.getByRole('button', { name: 'Confirmer la collecte' })).toBeDisabled();
  });

  it('affiche le blocage renvoyé par le serveur (429)', async () => {
    server.use(
      http.post('/api/reservations/:id/collect', () =>
        HttpResponse.json(
          {
            status: 429,
            code: 'PICKUP_CODE_LOCKED',
            message: 'x',
            details: { lockedUntil: new Date(Date.now() + 120_000).toISOString() },
          },
          { status: 429 },
        ),
      ),
    );
    renderPage();

    await typeCode('482915');

    expect(await screen.findByText(/Réessayez dans 2:00|Réessayez dans 1:5\d/)).toBeInTheDocument();
  });

  it('explique qu’une réservation expirée ne peut plus être collectée', async () => {
    server.use(
      http.post('/api/reservations/:id/collect', () =>
        HttpResponse.json(
          { status: 409, code: 'RESERVATION_EXPIRED', message: 'x' },
          { status: 409 },
        ),
      ),
    );
    renderPage();

    await typeCode('482915');

    expect(await screen.findByText('Le délai de réservation est écoulé.')).toBeInTheDocument();
  });

  it('indique quand la réservation est échue sans formulaire', async () => {
    server.use(
      http.get('/api/me/donations', () =>
        HttpResponse.json({
          content: [
            {
              id: 'd1',
              title: 'Tajine',
              type: 'PLAT',
              quantity: 3,
              weightKg: 2,
              expireAt: new Date(Date.now() + 3600_000).toISOString(),
              status: 'RESERVED',
              createdAt: new Date().toISOString(),
              reservationId: 'r1',
              reservationExpiresAt: new Date(Date.now() - 1000).toISOString(),
              associationName: 'Association Nour',
            },
          ],
          page: 0,
          size: 20,
          totalElements: 1,
          totalPages: 1,
        }),
      ),
    );
    renderPage();

    expect(
      await screen.findByText(/Le délai de réservation est écoulé : le don va redevenir/),
    ).toBeInTheDocument();
    expect(screen.queryByLabelText('Code de collecte (6 chiffres)')).not.toBeInTheDocument();
  });

  it('affiche un message quand il n’y a aucun don', async () => {
    server.use(
      http.get('/api/me/donations', () =>
        HttpResponse.json({ content: [], page: 0, size: 20, totalElements: 0, totalPages: 0 }),
      ),
    );
    renderPage();

    expect(await screen.findByText("Vous n'avez pas encore posté de don.")).toBeInTheDocument();
  });

  it('affiche le compte à rebours de la réservation, en orange, avec le formulaire de code', async () => {
    renderPage();

    const timer = await screen.findByRole('timer');
    expect(timer).toHaveTextContent(/^(9|10):\d\d$/);
    expect(timer).toHaveClass('text-orange-700');
    expect(screen.getAllByRole('timer')).toHaveLength(1);
  });

  it('relit l’état dès que le délai est écoulé et affiche le don de nouveau disponible', async () => {
    let calls = 0;
    server.use(
      http.get('/api/me/donations', () => {
        calls += 1;
        const released = calls > 1;
        return HttpResponse.json({
          content: [
            {
              id: '00000000-0000-0000-0000-000000001001',
              title: 'Couscous du restaurant',
              type: 'PLAT',
              quantity: 20,
              weightKg: 10,
              expireAt: new Date(Date.now() + 1_800_000).toISOString(),
              status: released ? 'AVAILABLE' : 'RESERVED',
              createdAt: new Date().toISOString(),
              ...(released
                ? {}
                : {
                    reservationId: '00000000-0000-0000-0000-000000002001',
                    reservationExpiresAt: new Date(Date.now() - 1000).toISOString(),
                    associationName: 'Association Al Amal',
                  }),
            },
          ],
          page: 0,
          size: 20,
          totalElements: 1,
          totalPages: 1,
        });
      }),
    );
    renderPage();

    expect(await screen.findByText('Disponible')).toBeInTheDocument();
    expect(calls).toBeGreaterThanOrEqual(2);
    expect(screen.queryByRole('timer')).not.toBeInTheDocument();
  });
});

describe('MyDonationsPage : modifier ou annuler un don (US-12)', () => {
  it('propose Modifier et Annuler seulement pour le don disponible, pas pour le don réservé', async () => {
    renderPage();
    await screen.findByRole('heading', { name: 'Pain du jour' });

    expect(screen.getAllByRole('button', { name: 'Modifier' })).toHaveLength(1);
    expect(screen.getAllByRole('button', { name: 'Annuler ce don' })).toHaveLength(1);
  });

  it('modifie le titre et la quantité puis affiche le don à jour', async () => {
    renderPage();
    const user = userEvent.setup();
    await screen.findByRole('heading', { name: 'Pain du jour' });

    await user.click(screen.getByRole('button', { name: 'Modifier' }));
    const title = screen.getByLabelText('Titre');
    expect(title).toHaveValue('Pain du jour');
    expect(screen.getByLabelText('Quantité (portions ou unités)')).toHaveValue(40);
    await user.clear(title);
    await user.type(title, 'Pain complet');
    await user.click(screen.getByRole('button', { name: 'Enregistrer' }));

    expect(await screen.findByRole('status')).toHaveTextContent('Don modifié.');
    expect(await screen.findByRole('heading', { name: 'Pain complet' })).toBeInTheDocument();
    expect(screen.queryByLabelText('Titre')).not.toBeInTheDocument();
  });

  describe('conservation et allergènes (US-09)', () => {
    async function openEditor() {
      renderPage();
      const user = userEvent.setup();
      await screen.findByRole('heading', { name: 'Pain du jour' });
      await user.click(screen.getByRole('button', { name: 'Modifier' }));
      return user;
    }

    it('affiche les options déjà remplies, dont un allergène hors de la liste proposée', async () => {
      await openEditor();

      expect(screen.getByRole('radio', { name: 'Température ambiante' })).toBeChecked();
      expect(screen.getByRole('radio', { name: 'Au chaud' })).not.toBeChecked();
      expect(screen.getByRole('checkbox', { name: 'Gluten' })).toBeChecked();
      expect(screen.getByRole('checkbox', { name: 'KIWI' })).toBeChecked();
      expect(screen.getByRole('checkbox', { name: 'Lait' })).not.toBeChecked();
      expect(screen.queryByRole('button', { name: 'Ne pas préciser' })).not.toBeInTheDocument();
    });

    it('envoie la nouvelle conservation et la liste d’allergènes modifiée', async () => {
      const user = await openEditor();

      await user.click(screen.getByRole('radio', { name: 'Au frais' }));
      await user.click(screen.getByRole('checkbox', { name: 'Lait' }));
      await user.click(screen.getByRole('checkbox', { name: 'KIWI' }));
      await user.click(screen.getByRole('button', { name: 'Enregistrer' }));

      expect(await screen.findByRole('status')).toHaveTextContent('Don modifié.');
      expect(lastUpdateDonationBody).toMatchObject({
        storage: 'FROID',
        allergens: ['GLUTEN', 'LAIT'],
      });
    });

    it('envoie une liste vide quand tous les allergènes sont retirés', async () => {
      const user = await openEditor();

      await user.click(screen.getByRole('checkbox', { name: 'Gluten' }));
      await user.click(screen.getByRole('checkbox', { name: 'KIWI' }));
      await user.click(screen.getByRole('button', { name: 'Enregistrer' }));

      expect(await screen.findByRole('status')).toHaveTextContent('Don modifié.');
      expect(lastUpdateDonationBody).toMatchObject({ allergens: [] });
      // Rouvert : la conservation est toujours renseignée, mais plus aucun allergène n'est coché.
      await user.click(await screen.findByRole('button', { name: 'Modifier' }));
      expect(screen.getByRole('checkbox', { name: 'Gluten' })).not.toBeChecked();
      expect(screen.queryByRole('checkbox', { name: 'KIWI' })).not.toBeInTheDocument();
    });

    it('garde les options repliées quand le don n’en déclare aucune', async () => {
      server.use(
        http.get('/api/me/donations', () =>
          HttpResponse.json({
            content: [
              {
                id: '00000000-0000-0000-0000-000000001002',
                title: 'Pain du jour',
                type: 'PAIN',
                quantity: 40,
                weightKg: 8,
                expireAt: new Date(Date.now() + 3 * 3600_000).toISOString(),
                status: 'AVAILABLE',
                createdAt: new Date().toISOString(),
                allergens: [],
              },
            ],
            page: 0,
            size: 20,
            totalElements: 1,
            totalPages: 1,
          }),
        ),
      );
      const user = await openEditor();

      expect(screen.queryByRole('radio')).not.toBeInTheDocument();
      await user.click(
        screen.getByRole('button', { name: /Ajouter la conservation et les allergènes/ }),
      );
      expect(screen.getByRole('radio', { name: 'Au chaud' })).not.toBeChecked();
    });
  });

  it('refuse une heure limite passée sans appeler le serveur', async () => {
    let calls = 0;
    server.use(
      http.put('/api/donations/:id', () => {
        calls += 1;
        return HttpResponse.json({});
      }),
    );
    renderPage();
    const user = userEvent.setup();
    await screen.findByRole('heading', { name: 'Pain du jour' });

    await user.click(screen.getByRole('button', { name: 'Modifier' }));
    fireEvent.change(screen.getByLabelText('À récupérer avant'), {
      target: { value: '2020-01-01T10:00' },
    });
    await user.click(screen.getByRole('button', { name: 'Enregistrer' }));

    expect(await screen.findByText(/dans le futur/i)).toBeInTheDocument();
    expect(calls).toBe(0);
  });

  it('annule le don après confirmation : il passe à Annulé et n’a plus d’actions', async () => {
    renderPage();
    const user = userEvent.setup();
    await screen.findByRole('heading', { name: 'Pain du jour' });

    await user.click(screen.getByRole('button', { name: 'Annuler ce don' }));
    expect(screen.getByText(/Les associations ne le verront plus/)).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Oui, annuler le don' }));

    expect(await screen.findByText('Annulé')).toBeInTheDocument();
    expect(screen.getAllByRole('status')[0]).toHaveTextContent('Don annulé');
    expect(screen.queryByRole('button', { name: 'Modifier' })).not.toBeInTheDocument();
  });

  it('ne fait rien si on garde le don', async () => {
    let calls = 0;
    server.use(
      http.delete('/api/donations/:id', () => {
        calls += 1;
        return new HttpResponse(null, { status: 204 });
      }),
    );
    renderPage();
    const user = userEvent.setup();
    await screen.findByRole('heading', { name: 'Pain du jour' });

    await user.click(screen.getByRole('button', { name: 'Annuler ce don' }));
    await user.click(screen.getByRole('button', { name: 'Non, le garder' }));

    expect(screen.getByRole('button', { name: 'Modifier' })).toBeInTheDocument();
    expect(calls).toBe(0);
  });

  it('explique que le don vient d’être réservé quand le serveur répond 409', async () => {
    server.use(
      http.put('/api/donations/:id', () =>
        HttpResponse.json(
          { code: 'DONATION_NOT_EDITABLE', message: 'Don réservé', status: 409 },
          { status: 409 },
        ),
      ),
    );
    renderPage();
    const user = userEvent.setup();
    await screen.findByRole('heading', { name: 'Pain du jour' });

    await user.click(screen.getByRole('button', { name: 'Modifier' }));
    await user.click(screen.getByRole('button', { name: 'Enregistrer' }));

    expect(await screen.findByRole('alert')).toHaveTextContent(/déjà réservé/);
  });

  it('toLocalInput donne une valeur datetime-local qui relit la même minute', () => {
    const iso = '2026-12-14T10:15:42Z';

    const local = toLocalInput(iso);

    expect(local).toMatch(/^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}$/);
    expect(new Date(local).getTime()).toBe(Math.floor(Date.parse(iso) / 60_000) * 60_000);
  });
});

describe('MyDonationsPage : annuler la réservation d’un don (US-20)', () => {
  it('propose d’annuler seulement pour le don réservé', async () => {
    renderPage();

    await screen.findByRole('heading', { name: 'Couscous du restaurant' });

    expect(screen.getAllByRole('button', { name: 'Annuler la réservation' })).toHaveLength(1);
  });

  it('annule après confirmation : le don redevient disponible et le code n’est plus demandé', async () => {
    renderPage();
    const user = userEvent.setup();

    await user.click(await screen.findByRole('button', { name: 'Annuler la réservation' }));
    expect(screen.getByText(/l'association sera prévenue/)).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Oui, annuler la réservation' }));

    expect(await screen.findByRole('status')).toHaveTextContent(
      'Réservation annulée : votre don est de nouveau disponible.',
    );
    await waitFor(() =>
      expect(screen.queryByLabelText('Code de collecte (6 chiffres)')).not.toBeInTheDocument(),
    );
    // Les deux dons sont maintenant disponibles : le donateur peut de nouveau les modifier ou les annuler.
    expect(screen.getAllByRole('button', { name: 'Annuler ce don' })).toHaveLength(2);
  });

  it('affiche l’erreur du serveur et relit l’état quand l’annulation est refusée', async () => {
    server.use(
      http.delete('/api/reservations/:id', () =>
        HttpResponse.json(
          { code: 'RESERVATION_NOT_ACTIVE', message: 'Plus active', status: 409 },
          { status: 409 },
        ),
      ),
    );
    renderPage();
    const user = userEvent.setup();

    await user.click(await screen.findByRole('button', { name: 'Annuler la réservation' }));
    await user.click(screen.getByRole('button', { name: 'Oui, annuler la réservation' }));

    expect(await screen.findByRole('alert')).toHaveTextContent(
      "Cette réservation n'est plus active",
    );
  });

  it('affiche la date de chaque don', async () => {
    renderPage();

    await screen.findByRole('heading', { name: 'Couscous du restaurant' });
    expect(screen.getAllByText(/Posté le/)).toHaveLength(2);
  });

  it('pagine l’historique : la page suivante est demandée au serveur', async () => {
    const user = userEvent.setup();
    const requested: string[] = [];
    server.use(
      http.get('/api/me/donations', ({ request }) => {
        const page = new URL(request.url).searchParams.get('page') ?? '0';
        requested.push(page);
        return HttpResponse.json({
          content: [
            {
              id: `00000000-0000-0000-0000-00000000100${page}`,
              title: `Don de la page ${Number(page) + 1}`,
              type: 'PAIN',
              quantity: 1,
              weightKg: 1,
              expireAt: new Date(Date.now() - 60_000).toISOString(),
              status: 'EXPIRED',
              createdAt: new Date(Date.now() - 86_400_000).toISOString(),
            },
          ],
          page: Number(page),
          size: 20,
          totalElements: 2,
          totalPages: 2,
        });
      }),
    );
    renderPage();

    expect(await screen.findByText('Page 1 sur 2')).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Suivant' }));

    expect(await screen.findByRole('heading', { name: 'Don de la page 2' })).toBeInTheDocument();
    expect(requested).toEqual(['0', '1']);
  });

  describe('scan du QR code', () => {
    beforeEach(() => {
      cameraAvailable = true;
    });

    it('confirme la collecte avec le QR de l’association', async () => {
      renderPage();

      await scan(mockQrToken(RESERVATION_ID));

      expect(await screen.findByRole('status')).toHaveTextContent('Collecte confirmée : 10 kg');
    });

    it('refuse un QR falsifié et dit combien d’essais restent', async () => {
      renderPage();

      await scan(`${RESERVATION_ID}.signature-falsifiee`);

      expect(
        await screen.findByText('QR code invalide. Il vous reste 4 essais.'),
      ).toBeInTheDocument();
    });

    it('écarte le QR d’une autre réservation sans appeler le serveur', async () => {
      let called = false;
      server.use(
        http.post('/api/reservations/:id/collect', () => {
          called = true;
          return new HttpResponse(null, { status: 500 });
        }),
      );
      renderPage();

      await scan(mockQrToken('00000000-0000-0000-0000-00000000beef'));

      expect(await screen.findByText(/ne correspond pas à ce don/)).toBeInTheDocument();
      expect(called).toBe(false);
    });

    it('bloque la validation après 5 QR faux, le bon QR aussi', async () => {
      renderPage();

      for (let i = 0; i < 5; i += 1) {
        await scan(`${RESERVATION_ID}.faux-${i}`);
        await screen.findByText(/QR code invalide|Trop de codes faux/);
      }

      expect(
        await screen.findByText(/Trop de codes faux. Réessayez dans 5:0\d\./),
      ).toBeInTheDocument();
      expect(
        screen.getByRole('button', { name: "Scanner le QR code de l'association" }),
      ).toBeDisabled();
    });

    it('propose la saisie du code quand la caméra est indisponible', async () => {
      cameraAvailable = false;
      renderPage();

      await scan('');

      expect(await screen.findByText(/Caméra indisponible/)).toBeInTheDocument();
      expect(screen.getByLabelText('Code de collecte (6 chiffres)')).toBeEnabled();
    });
  });

  describe('réclamation « j’étais sur place »', () => {
    const DISPUTED_RESERVATION = '00000000-0000-0000-0000-000000002003';

    it('ne montre aucune demande de confirmation sans réclamation', async () => {
      renderPage();

      await screen.findByRole('heading', { name: 'Couscous du restaurant' });
      expect(screen.queryByRole('button', { name: 'Oui, elle est venue' })).not.toBeInTheDocument();
    });

    it('confirmé : la collecte est enregistrée et la demande disparaît', async () => {
      await openDispute(DISPUTED_RESERVATION, 'Nous étions devant la porte');
      renderPage();

      expect(
        await screen.findByText(
          "L'association « Association Al Amal » dit être venue chercher ce don à l'heure prévue. Confirmez-vous ?",
        ),
      ).toBeInTheDocument();
      expect(screen.getByText('Son message : Nous étions devant la porte')).toBeInTheDocument();

      await userEvent.click(screen.getByRole('button', { name: 'Oui, elle est venue' }));

      expect(await screen.findByText('Merci : la collecte est enregistrée.')).toBeInTheDocument();
      expect(lastDisputeAnswer).toEqual({ by: 'DONOR', value: true });
      await waitFor(() =>
        expect(
          screen.queryByRole('button', { name: 'Oui, elle est venue' }),
        ).not.toBeInTheDocument(),
      );
      expect(screen.getByText('Récupéré')).toBeInTheDocument();
    });

    it('refusé : la non-collecte est maintenue et la demande disparaît', async () => {
      await openDispute(DISPUTED_RESERVATION);
      renderPage();

      await userEvent.click(
        await screen.findByRole('button', { name: "Non, elle n'est pas venue" }),
      );

      expect(await screen.findByText('Merci : la non-collecte est maintenue.')).toBeInTheDocument();
      expect(lastDisputeAnswer).toEqual({ by: 'DONOR', value: false });
      await waitFor(() =>
        expect(
          screen.queryByRole('button', { name: 'Oui, elle est venue' }),
        ).not.toBeInTheDocument(),
      );
      expect(screen.getByText('Expiré')).toBeInTheDocument();
    });

    it('affiche l’erreur quand le don a été repris par quelqu’un d’autre', async () => {
      await openDispute(DISPUTED_RESERVATION);
      server.use(
        http.post('/api/reservations/:id/dispute/respond', () =>
          HttpResponse.json(
            { status: 409, code: 'DISPUTE_DONATION_TAKEN', message: 'x' },
            { status: 409 },
          ),
        ),
      );
      renderPage();

      await userEvent.click(await screen.findByRole('button', { name: 'Oui, elle est venue' }));

      expect(await screen.findByRole('alert')).toHaveTextContent(
        "Le don a été réservé ou collecté par quelqu'un d'autre",
      );
    });
  });
});
