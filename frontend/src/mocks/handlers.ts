import { http, HttpResponse } from 'msw';

/** Données simulées tant que le backend n'est pas branché (npm run dev:mock). Suit docs/api/openapi.yaml. */
const error = (status: number, code: string, message: string, path: string) =>
  HttpResponse.json(
    { timestamp: new Date().toISOString(), status, code, message, path },
    { status },
  );

/** État du dossier association simulé (en mémoire, remis à zéro au rechargement). */
const verification = {
  status: 'PENDING',
  dossierSubmitted: false,
  rejectionReason: null as string | null,
  legalName: 'Association Al Amal',
  registrationNumber: 'REC-123',
};

/** Dossiers à valider simulés (espace admin). */
const initialToValidate = () => [
  {
    id: '00000000-0000-0000-0000-000000000301',
    name: 'Association Nour',
    email: 'nour@demo.ma',
    phone: '+212600000301',
    legalName: 'Association Nour pour la solidarité',
    registrationNumber: 'REC-2020-045',
    registrationDate: '2020-05-01',
    managerName: 'Fatima Zahra',
    managerPhone: '+212600000302',
    distributionAddress: 'Rue 12, Daoudiate, Marrakech',
    status: 'PENDING',
    reason: null,
  },
];
let toValidate = initialToValidate();

/** Remet les données simulées à l'état initial (utilisé entre deux tests). */
export function resetMockData() {
  toValidate = initialToValidate();
}

const inHours = (h: number) => new Date(Date.now() + h * 3600_000).toISOString();

/** Dons proches simulés (carte des dons). */
const nearbyDonations = () => [
  {
    id: '00000000-0000-0000-0000-000000001001',
    title: 'Couscous du restaurant',
    type: 'PLAT',
    quantity: 20,
    weightKg: 10,
    expireAt: inHours(0.5),
    status: 'AVAILABLE',
    createdAt: new Date().toISOString(),
    latitude: 31.6258,
    longitude: -7.9891,
    distanceKm: 1.2,
    donorName: 'Restaurant Médina',
  },
  {
    id: '00000000-0000-0000-0000-000000001002',
    title: 'Pain du jour',
    type: 'PAIN',
    quantity: 40,
    weightKg: 8,
    expireAt: inHours(3),
    status: 'AVAILABLE',
    createdAt: new Date().toISOString(),
    latitude: 31.6345,
    longitude: -8.0095,
    distanceKm: 2.8,
    donorName: 'Boulangerie Guéliz',
  },
];

/** Détail d'un don simulé : le 1002 est disponible, le 1001 est réservé par l'association connectée, le reste est introuvable. */
const donationDetail = (id: string) => {
  const base = nearbyDonations().find((d) => d.id === id);
  if (!base) return null;
  const reserved = id.endsWith('1001');
  return {
    ...base,
    description: 'Couscous aux sept légumes, préparé ce midi.',
    storage: 'CHAUD',
    allergens: ['GLUTEN'],
    status: reserved ? 'RESERVED' : 'AVAILABLE',
    reservedByMe: reserved,
    donorPhone: reserved ? '+212600000001' : undefined,
  };
};

export const handlers = [
  http.post('/api/auth/register', async ({ request }) => {
    const body = (await request.json()) as { email: string; type: string };
    if (body.email === 'deja@n3awen.ma') {
      return error(409, 'EMAIL_ALREADY_USED', 'EMAIL_ALREADY_USED', '/api/auth/register');
    }
    return HttpResponse.json(
      {
        id: crypto.randomUUID(),
        status: body.type === 'ASSOCIATION' ? 'PENDING' : 'ACTIVE',
        message: 'Un lien de confirmation a été envoyé par email.',
      },
      { status: 201 },
    );
  }),

  http.post('/api/auth/login', async ({ request }) => {
    const { email, password } = (await request.json()) as { email: string; password: string };
    if (password !== 'secret123') {
      return error(401, 'INVALID_CREDENTIALS', 'INVALID_CREDENTIALS', '/api/auth/login');
    }
    const role = email.startsWith('asso')
      ? 'ASSOCIATION'
      : email.startsWith('admin')
        ? 'ADMIN'
        : 'DONOR';
    return HttpResponse.json({
      accessToken: 'mock-access-token',
      refreshToken: 'mock-refresh-token',
      expiresInSeconds: 900,
      role,
      status: 'ACTIVE',
    });
  }),

  http.get('/api/associations/me/verification', () => HttpResponse.json(verification)),

  http.post('/api/associations/me/verification', async ({ request }) => {
    const form = await request.formData();
    if (form.get('registrationNumber') === 'DEJA-PRIS') {
      return error(
        409,
        'REGISTRATION_NUMBER_TAKEN',
        'REGISTRATION_NUMBER_TAKEN',
        '/api/associations/me/verification',
      );
    }
    verification.status = 'PENDING';
    verification.dossierSubmitted = true;
    verification.legalName = String(form.get('legalName'));
    verification.registrationNumber = String(form.get('registrationNumber'));
    return HttpResponse.json(verification);
  }),

  http.get('/api/admin/associations', () =>
    HttpResponse.json({
      content: toValidate,
      page: 0,
      size: 20,
      totalElements: toValidate.length,
      totalPages: 1,
    }),
  ),

  http.get('/api/admin/associations/:id/document', () =>
    HttpResponse.json({ url: 'https://example.org/recepisse.pdf', expiresInSeconds: 300 }),
  ),

  http.patch('/api/admin/associations/:id/verification', async ({ params, request }) => {
    const { decision, reason } = (await request.json()) as { decision: string; reason?: string };
    if (decision !== 'APPROVED' && !reason) {
      return error(400, 'VALIDATION_ERROR', 'VALIDATION_ERROR', request.url);
    }
    toValidate = toValidate.filter((a) => a.id !== params.id);
    return new HttpResponse(null, { status: 204 });
  }),

  http.post('/api/auth/logout', () => new HttpResponse(null, { status: 204 })),

  http.get('/api/donations', ({ request }) => {
    const url = new URL(request.url);
    const type = url.searchParams.get('type');
    const urgent = url.searchParams.get('urgent') === 'true';
    const radius = Number(url.searchParams.get('radiusKm') ?? 5);
    const content = nearbyDonations().filter(
      (d) =>
        (!type || d.type === type) &&
        d.distanceKm <= radius &&
        (!urgent || new Date(d.expireAt).getTime() - Date.now() < 3600_000),
    );
    return HttpResponse.json({
      content,
      page: 0,
      size: 20,
      totalElements: content.length,
      totalPages: 1,
    });
  }),

  http.get('/api/donations/:id', ({ params, request }) => {
    const detail = donationDetail(String(params.id));
    return detail
      ? HttpResponse.json(detail)
      : error(404, 'DONATION_NOT_FOUND', 'DONATION_NOT_FOUND', new URL(request.url).pathname);
  }),

  http.post('/api/donations', async ({ request }) => {
    const body = (await request.json()) as { title: string; quantity: number; expireAt: string };
    return HttpResponse.json(
      {
        id: crypto.randomUUID(),
        title: body.title,
        type: 'AUTRE',
        quantity: body.quantity,
        weightKg: body.quantity * 0.5,
        expireAt: body.expireAt,
        status: 'AVAILABLE',
        createdAt: new Date().toISOString(),
      },
      { status: 201 },
    );
  }),
];
