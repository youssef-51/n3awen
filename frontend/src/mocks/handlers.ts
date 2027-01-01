import { http, HttpResponse } from 'msw';

/** Données simulées tant que le backend n'est pas branché (npm run dev:mock). Suit docs/api/openapi.yaml. */
const error = (
  status: number,
  code: string,
  message: string,
  path: string,
  details?: Record<string, unknown>,
) =>
  HttpResponse.json(
    { timestamp: new Date().toISOString(), status, code, message, path, details },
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

/** Comptes simulés (écran admin « Utilisateurs », US-05). */
const initialUsers = () => [
  {
    id: '00000000-0000-0000-0000-000000000501',
    type: 'DONOR',
    status: 'ACTIVE',
    name: 'Restaurant Dar Zitoun',
    email: 'darzitoun@demo.ma',
    verificationStatus: null,
    legalName: null,
    registrationNumber: null,
    createdAt: '2026-12-01T09:00:00Z',
  },
  {
    id: '00000000-0000-0000-0000-000000000502',
    type: 'ASSOCIATION',
    status: 'SUSPENDED',
    name: 'Yasmine',
    email: 'alamal@demo.ma',
    verificationStatus: 'APPROVED',
    legalName: 'Association Al Amal',
    registrationNumber: 'REC-123',
    createdAt: '2026-12-02T09:00:00Z',
  },
  {
    id: '00000000-0000-0000-0000-000000000503',
    type: 'ADMIN',
    status: 'ACTIVE',
    name: 'Admin N3awen',
    email: 'admin@demo.ma',
    verificationStatus: null,
    legalName: null,
    registrationNumber: null,
    createdAt: '2026-11-30T09:00:00Z',
  },
];
let users = initialUsers();
/** Dernier changement de statut reçu par le faux serveur. */
export let lastStatusChange: { id: string; status: string; reason?: string } | null = null;

/** Signalements simulés (écran admin « Signalements », US-28). */
const initialAdminReports = () => [
  {
    id: '00000000-0000-0000-0000-000000007001',
    donationId: '00000000-0000-0000-0000-000000001001',
    donationTitle: 'Couscous du restaurant',
    donationStatus: 'AVAILABLE',
    reporterId: '00000000-0000-0000-0000-000000000502',
    reporterName: 'Association Al Amal',
    reporterType: 'ASSOCIATION',
    reason: 'PRODUIT_PERIME',
    comment: 'Le couscous sentait mauvais',
    status: 'OPEN',
    createdAt: '2026-12-05T09:00:00Z',
  },
  {
    id: '00000000-0000-0000-0000-000000007002',
    donationId: '00000000-0000-0000-0000-000000001002',
    donationTitle: 'Pain du jour',
    donationStatus: 'HIDDEN',
    reporterId: '00000000-0000-0000-0000-000000000504',
    reporterName: 'Association Nour',
    reporterType: 'ASSOCIATION',
    reason: 'INFORMATIONS_TROMPEUSES',
    comment: null,
    status: 'OPEN',
    createdAt: '2026-12-06T09:00:00Z',
  },
];
let adminReports = initialAdminReports();
/** Dernières décisions reçues par le faux serveur (signalement, visibilité d'un don). */
export let lastReportDecision: { id: string; decision: string } | null = null;
export let lastVisibilityChange: {
  id: string;
  hidden: boolean;
  delete?: boolean;
  reason?: string;
} | null = null;

/** Associations bloquées simulées (écran admin « Blocages »). */
const initialBlocked = () => [
  {
    id: '00000000-0000-0000-0000-000000000401',
    name: 'Association Al Amal',
    blockedUntil: new Date(Date.now() + 5 * 3600_000).toISOString(),
    recentBlocks: 1,
  },
  {
    id: '00000000-0000-0000-0000-000000000402',
    name: 'Association Tilila',
    blockedUntil: new Date(Date.now() + 20 * 3600_000).toISOString(),
    recentBlocks: 3,
  },
];
let blocked = initialBlocked();

/**
 * Réclamation « j'étais sur place » (N3W-51) sur la réservation libérée 2003 (don « Viennoiseries ») : une seule
 * réclamation simulée, partagée entre l'association (dépôt), le donateur (réponse) et l'admin (décision).
 */
const DISPUTE_RESERVATION_ID = '00000000-0000-0000-0000-000000002003';
const DISPUTE_DONATION_ID = '00000000-0000-0000-0000-000000001004';
type MockDispute = { status: 'PENDING' | 'ACCEPTED' | 'REJECTED' | null; reason: string | null };
const initialDispute = (): MockDispute => ({ status: null, reason: null });
let dispute = initialDispute();
/** Dernier corps reçu par POST /api/reservations/:id/dispute. */
export let lastDisputeBody: Record<string, unknown> | null = null;
/** Dernière décision reçue : donateur (/dispute/respond) ou admin (/resolve). */
export let lastDisputeAnswer: { by: 'DONOR' | 'ADMIN'; value: boolean } | null = null;

const inHours = (h: number) => new Date(Date.now() + h * 3600_000).toISOString();
const inMinutes = (m: number) => new Date(Date.now() + m * 60_000).toISOString();

/** Réservations simulées de l'association connectée : la 2001 existe déjà (don 1001). */
type MockReservation = {
  id: string;
  donationId: string;
  status: 'ACTIVE' | 'CANCELLED';
  reservedAt: string;
  expiresAt: string;
  idempotencyKey: string;
};
const initialReservations = (): MockReservation[] => [
  {
    id: '00000000-0000-0000-0000-000000002001',
    donationId: '00000000-0000-0000-0000-000000001001',
    status: 'ACTIVE',
    reservedAt: inMinutes(-5),
    expiresAt: inMinutes(10),
    idempotencyKey: 'seed',
  },
];
let reservations = initialReservations();
const MAX_ACTIVE_RESERVATIONS = 3;
/** Une réservation annulée libère le don et ne compte plus dans le plafond. */
const isActive = (r: MockReservation) => r.status === 'ACTIVE';

/** Réservation telle que l'API la renvoie (sans la clé d'idempotence interne). */
const publicReservation = (r: MockReservation) => ({
  id: r.id,
  donationId: r.donationId,
  status: r.status,
  reservedAt: r.reservedAt,
  expiresAt: r.expiresAt,
});

/** Collecte simulée (côté donateur) : code juste 482915, 5 codes faux de suite bloquent 5 minutes. */
const MAX_FAILED_CODES = 5;
/** Jeton du QR simulé : l'identifiant de la réservation, comme le vrai, suivi d'une signature fixe. */
export const mockQrToken = (reservationId: string) => `${reservationId}.mock-signature`;
const PIXEL_PNG =
  'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg==';

const initialCollect = () => ({ failed: 0, lockedUntil: null as number | null, collected: false });
let collect = initialCollect();

/** « Pain du jour » (don 1002, disponible) : modifiable et annulable par son donateur (US-12). */
const BREAD_ID = '00000000-0000-0000-0000-000000001002';
const initialBread = () => ({
  title: 'Pain du jour',
  quantity: 40,
  expireAt: inHours(3),
  cancelled: false,
  storage: 'AMBIANT' as string | undefined,
  allergens: ['GLUTEN', 'KIWI'] as string[],
});
let bread = initialBread();

/** Profil simulé (US-04). Le consentement de géolocalisation est donné par l'utilisateur, jamais par défaut. */
const initialProfile = () => ({
  id: '00000000-0000-0000-0000-000000000001',
  type: 'DONOR',
  status: 'ACTIVE',
  name: 'Restaurant Al Baraka',
  email: 'baraka@demo.ma',
  phone: '+212611111111' as string | null,
  quartier: 'Guéliz' as string | null,
  address: '12 rue de Yougoslavie' as string | null,
  latitude: 31.63,
  longitude: -8.0,
  points: 120,
  blockedUntil: null,
  locale: 'fr',
  photoUrl: null as string | null,
  geolocationConsent: false,
  geolocationConsentAt: null as string | null,
  badges: ['HERO'],
  earnedBadges: [
    {
      code: 'HERO',
      name: 'Héros Anti-Gaspillage',
      thresholdKg: 100,
      earnedAt: '2026-12-03T10:00:00Z',
    },
  ],
  verificationStatus: null,
  donorCategory: 'RESTAURANT' as string | null,
});
let profile = initialProfile();
/** Dons déjà signalés par le compte simulé, et dernier signalement reçu (US-28). */
let reportedDonations = new Set<string>();
export let lastReport: { donationId: string; reason: string; comment?: string } | null = null;
/** Vrai une fois DELETE /api/users/me appelé. */
export let accountDeleted = false;

/** Deux dons proches arrivés il y a 5 minutes, non lus (association connectée). */
const initialNotifications = () => [
  {
    id: '00000000-0000-0000-0000-000000003002',
    type: 'donation.created',
    title: 'Nouveau don',
    message: 'Nouveau don à 3,3 km : Pain du jour',
    donationId: '00000000-0000-0000-0000-000000001002',
    read: false,
    createdAt: inMinutes(-5),
  },
  {
    id: '00000000-0000-0000-0000-000000003001',
    type: 'donation.created',
    title: 'Nouveau don',
    message: 'Nouveau don à 800 m : Couscous du restaurant',
    donationId: '00000000-0000-0000-0000-000000001001',
    read: false,
    createdAt: inMinutes(-6),
  },
];
let notifications = initialNotifications();

/** Dernier corps reçu par POST /api/donations : les tests y lisent ce que le formulaire a vraiment envoyé. */
export let lastCreateDonationBody: Record<string, unknown> | null = null;
/** Idem pour PUT /api/donations/:id (modification d'un don). */
export let lastUpdateDonationBody: Record<string, unknown> | null = null;

/** Remet les données simulées à l'état initial (utilisé entre deux tests). */
export function resetMockData() {
  toValidate = initialToValidate();
  blocked = initialBlocked();
  users = initialUsers();
  lastStatusChange = null;
  adminReports = initialAdminReports();
  lastReportDecision = null;
  lastVisibilityChange = null;
  dispute = initialDispute();
  lastDisputeBody = null;
  lastDisputeAnswer = null;
  reservations = initialReservations();
  collect = initialCollect();
  bread = initialBread();
  profile = initialProfile();
  accountDeleted = false;
  reportedDonations = new Set();
  lastReport = null;
  notifications = initialNotifications();
  lastCreateDonationBody = null;
  lastUpdateDonationBody = null;
}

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

/** Détail d'un don simulé : réservé (par l'association connectée) dès qu'une réservation existe. */
const donationDetail = (id: string) => {
  const base = nearbyDonations().find((d) => d.id === id);
  if (!base) return null;
  const reserved = reservations.some((r) => r.donationId === id && isActive(r));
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

/** Mêmes quartiers que le serveur (Quartiers.java), les 5 pilotes d'abord ; tous ont leur classement. */
const QUARTIERS = [
  'Guéliz',
  'Médina',
  'Daoudiate',
  'Massira',
  'Sidi Youssef Ben Ali',
  'Agdal',
  'Amerchich',
  'Annakhil',
  'Azzouzia',
  'Bab Doukkala',
  'Hivernage',
  'Issil',
  'Kasbah',
  'Mellah',
  'Mhamid',
  'Palmeraie',
  'Semlalia',
  'Sidi Ghanem',
  'Targa',
];

const MOCK_SESSION_KEY = 'n3awen.mock.session';

/** Simule le cookie de refresh token du vrai serveur : rôle de la dernière connexion, effacé à la déconnexion. */
function rememberMockSession(role: string | null) {
  try {
    if (role) window.sessionStorage.setItem(MOCK_SESSION_KEY, role);
    else window.sessionStorage.removeItem(MOCK_SESSION_KEY);
  } catch {
    // stockage indisponible : pas de restauration de session dans la démo
  }
}

function mockSessionRole() {
  try {
    return window.sessionStorage.getItem(MOCK_SESSION_KEY);
  } catch {
    return null;
  }
}

export const handlers = [
  http.get('/api/public/quartiers', () => HttpResponse.json(QUARTIERS)),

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

  http.get('/api/auth/confirm-email', ({ request }) => {
    const token = new URL(request.url).searchParams.get('token');
    if (token === 'expire') {
      return error(401, 'INVALID_TOKEN', 'Lien expiré ou déjà utilisé', '/api/auth/confirm-email');
    }
    return new HttpResponse(null, { status: 204 });
  }),

  http.post('/api/auth/resend-confirmation', () => new HttpResponse(null, { status: 204 })),

  http.post('/api/auth/forgot-password', () => new HttpResponse(null, { status: 204 })),

  http.post('/api/auth/reset-password', async ({ request }) => {
    const { token } = (await request.json()) as { token: string };
    if (token === 'expire') {
      return error(401, 'INVALID_TOKEN', 'Lien expiré ou déjà utilisé', '/api/auth/reset-password');
    }
    return new HttpResponse(null, { status: 204 });
  }),

  http.post('/api/users/me/password', async ({ request }) => {
    const { currentPassword } = (await request.json()) as { currentPassword: string };
    if (currentPassword !== 'secret123') {
      return error(
        400,
        'CURRENT_PASSWORD_INVALID',
        'Mot de passe actuel incorrect',
        '/api/users/me/password',
      );
    }
    return HttpResponse.json({
      accessToken: 'mock-access-token-2',
      expiresInSeconds: 900,
      role: 'DONOR',
      status: 'ACTIVE',
    });
  }),

  http.post('/api/auth/login', async ({ request }) => {
    const { email, password } = (await request.json()) as { email: string; password: string };
    if (password !== 'secret123') {
      return error(401, 'INVALID_CREDENTIALS', 'INVALID_CREDENTIALS', '/api/auth/login');
    }
    if (email.startsWith('nonconfirme')) {
      return error(403, 'EMAIL_NOT_CONFIRMED', 'EMAIL_NOT_CONFIRMED', '/api/auth/login');
    }
    const role = email.startsWith('asso')
      ? 'ASSOCIATION'
      : email.startsWith('admin')
        ? 'ADMIN'
        : 'DONOR';
    rememberMockSession(role);
    return HttpResponse.json({
      accessToken: 'mock-access-token',
      expiresInSeconds: 900,
      role,
      status: 'ACTIVE',
    });
  }),

  // Le vrai serveur lit le cookie HttpOnly ; ici, un drapeau en sessionStorage joue ce rôle (survit à un rechargement).
  http.post('/api/auth/refresh', () => {
    const role = mockSessionRole();
    if (!role) {
      return error(401, 'INVALID_TOKEN', 'INVALID_TOKEN', '/api/auth/refresh');
    }
    return HttpResponse.json({
      accessToken: 'mock-access-token',
      expiresInSeconds: 900,
      role,
      status: 'ACTIVE',
    });
  }),

  http.post('/api/auth/logout', () => {
    rememberMockSession(null);
    return new HttpResponse(null, { status: 204 });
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

  http.get('/api/admin/users', ({ request }) => {
    const url = new URL(request.url);
    const type = url.searchParams.get('type');
    const status = url.searchParams.get('status');
    const content = users.filter(
      (u) => (!type || u.type === type) && (!status || u.status === status),
    );
    return HttpResponse.json({
      content,
      page: 0,
      size: 20,
      totalElements: content.length,
      totalPages: 1,
    });
  }),

  http.patch('/api/admin/users/:id/status', async ({ params, request }) => {
    const { status, reason } = (await request.json()) as { status: string; reason?: string };
    const user = users.find((u) => u.id === params.id);
    if (!user) return error(404, 'USER_NOT_FOUND', 'USER_NOT_FOUND', request.url);
    if (status !== 'ACTIVE' && !reason) {
      return error(400, 'VALIDATION_ERROR', 'VALIDATION_ERROR', request.url);
    }
    lastStatusChange = { id: String(params.id), status, reason };
    user.status = status;
    return new HttpResponse(null, { status: 204 });
  }),

  http.get('/api/admin/reports', ({ request }) => {
    const status = new URL(request.url).searchParams.get('status') ?? 'OPEN';
    const content = adminReports.filter((r) => r.status === status);
    return HttpResponse.json({
      content,
      page: 0,
      size: 20,
      totalElements: content.length,
      totalPages: 1,
    });
  }),

  http.patch('/api/admin/reports/:id', async ({ params, request }) => {
    const { decision } = (await request.json()) as { decision: string };
    const report = adminReports.find((r) => r.id === params.id);
    if (!report) return error(404, 'REPORT_NOT_FOUND', 'REPORT_NOT_FOUND', request.url);
    if (report.status !== 'OPEN') {
      return error(409, 'INVALID_STATUS_TRANSITION', 'INVALID_STATUS_TRANSITION', request.url);
    }
    lastReportDecision = { id: String(params.id), decision };
    report.status = decision;
    // Un signalement d'association écarté peut faire repasser un don masqué sous 3 signalements : il revient.
    if (
      decision === 'REJECTED' &&
      report.reporterType === 'ASSOCIATION' &&
      report.donationStatus === 'HIDDEN'
    ) {
      const stillOpen = adminReports.filter(
        (r) =>
          r.donationId === report.donationId &&
          r.status === 'OPEN' &&
          r.reporterType === 'ASSOCIATION',
      ).length;
      if (stillOpen < 3) {
        adminReports.forEach((r) => {
          if (r.donationId === report.donationId) r.donationStatus = 'AVAILABLE';
        });
      }
    }
    return new HttpResponse(null, { status: 204 });
  }),

  http.patch('/api/admin/donations/:id/visibility', async ({ params, request }) => {
    const body = (await request.json()) as { hidden: boolean; delete?: boolean; reason?: string };
    const reports = adminReports.filter((r) => r.donationId === params.id);
    if (reports.length === 0)
      return error(404, 'DONATION_NOT_FOUND', 'DONATION_NOT_FOUND', request.url);
    if (body.hidden && !body.reason) {
      return error(400, 'VALIDATION_ERROR', 'VALIDATION_ERROR', request.url);
    }
    const current = reports[0].donationStatus;
    const allowed = body.hidden
      ? body.delete
        ? ['AVAILABLE', 'HIDDEN']
        : ['AVAILABLE']
      : ['HIDDEN'];
    if (!allowed.includes(current)) {
      return error(409, 'INVALID_STATUS_TRANSITION', 'INVALID_STATUS_TRANSITION', request.url);
    }
    lastVisibilityChange = { id: String(params.id), ...body };
    const next = body.hidden ? (body.delete ? 'CANCELLED' : 'HIDDEN') : 'AVAILABLE';
    for (const r of reports) {
      r.donationStatus = next;
      if (r.status === 'OPEN') r.status = body.hidden ? 'ACCEPTED' : 'REJECTED';
    }
    return new HttpResponse(null, { status: 204 });
  }),

  http.get('/api/admin/associations/blocked', () => HttpResponse.json(blocked)),

  http.delete('/api/admin/associations/:id/block', ({ params, request }) => {
    if (!blocked.some((a) => a.id === params.id)) {
      return error(409, 'ASSOCIATION_NOT_BLOCKED', 'ASSOCIATION_NOT_BLOCKED', request.url);
    }
    blocked = blocked.filter((a) => a.id !== params.id);
    return new HttpResponse(null, { status: 204 });
  }),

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

  http.post('/api/donations/:id/reports', async ({ params, request }) => {
    const path = new URL(request.url).pathname;
    const body = (await request.json()) as { reason?: string; comment?: string };
    const donationId = String(params.id);
    if (!body.reason) return error(400, 'VALIDATION_ERROR', 'reason : obligatoire', path);
    if (reportedDonations.has(donationId)) {
      return error(409, 'REPORT_ALREADY_FILED', 'REPORT_ALREADY_FILED', path);
    }
    reportedDonations.add(donationId);
    lastReport = { donationId, reason: body.reason, comment: body.comment };
    return new HttpResponse(null, { status: 201 });
  }),

  http.post('/api/donations/:id/reservations', ({ params, request }) => {
    const path = new URL(request.url).pathname;
    const key = request.headers.get('Idempotency-Key');
    if (!key) {
      return error(400, 'VALIDATION_ERROR', 'En-tête manquant : Idempotency-Key', path);
    }
    const donationId = String(params.id);
    const replay = reservations.find((r) => r.idempotencyKey === key);
    if (replay) {
      return HttpResponse.json(publicReservation(replay), { status: 200 }); // rejeu : même réservation, sans le code
    }
    if (!nearbyDonations().some((d) => d.id === donationId)) {
      return error(404, 'DONATION_NOT_FOUND', 'DONATION_NOT_FOUND', path);
    }
    if (reservations.some((r) => r.donationId === donationId && isActive(r))) {
      return error(409, 'DONATION_NOT_AVAILABLE', "Ce don n'est plus disponible", path);
    }
    if (reservations.filter(isActive).length >= MAX_ACTIVE_RESERVATIONS) {
      return error(409, 'TOO_MANY_ACTIVE_RESERVATIONS', '3 réservations actives au maximum', path);
    }
    const created: MockReservation = {
      id: crypto.randomUUID(),
      donationId,
      status: 'ACTIVE',
      reservedAt: new Date().toISOString(),
      expiresAt: inMinutes(15),
      idempotencyKey: key,
    };
    reservations.push(created);
    return HttpResponse.json(
      { ...publicReservation(created), pickupCode: '482915' },
      { status: 201 },
    );
  }),

  http.get('/api/reservations/:id', ({ params, request }) => {
    const found = reservations.find((r) => r.id === params.id);
    if (!found) {
      return error(
        404,
        'RESERVATION_NOT_FOUND',
        'RESERVATION_NOT_FOUND',
        new URL(request.url).pathname,
      );
    }
    return HttpResponse.json(publicReservation(found));
  }),

  /**
   * Annulation d'une réservation (US-20) : l'association ou le donateur, mêmes règles que le serveur.
   * Déjà collectée ou annulée : 409 RESERVATION_NOT_ACTIVE ; délai écoulé : 409 RESERVATION_EXPIRED.
   */
  http.delete('/api/reservations/:id', ({ params, request }) => {
    const path = new URL(request.url).pathname;
    const found = reservations.find((r) => r.id === params.id);
    if (!found) return error(404, 'RESERVATION_NOT_FOUND', 'RESERVATION_NOT_FOUND', path);
    if (!isActive(found) || collect.collected) {
      return error(409, 'RESERVATION_NOT_ACTIVE', "Cette réservation n'est plus active", path);
    }
    if (Date.parse(found.expiresAt) <= Date.now()) {
      return error(409, 'RESERVATION_EXPIRED', 'Le délai de réservation est écoulé', path);
    }
    found.status = 'CANCELLED';
    return new HttpResponse(null, { status: 204 });
  }),

  /** « Mes dons » du donateur : le don 1001 est réservé (réservation 2001) tant que la collecte n'est pas confirmée. */
  http.get('/api/users/me', () => HttpResponse.json(profile)),

  /** Suppression du compte (US-06) : le faux serveur enregistre seulement qu'elle a eu lieu. */
  http.delete('/api/users/me', () => {
    accountDeleted = true;
    return new HttpResponse(null, { status: 204 });
  }),

  /** Champ absent = inchangé ; chaîne vide = effacer. Même règle que le serveur. */
  http.patch('/api/users/me', async ({ request }) => {
    const body = (await request.json()) as Record<string, unknown>;
    const text = (value: unknown, current: string | null) =>
      typeof value === 'string' ? value.trim() || null : current;
    profile = {
      ...profile,
      name: typeof body.name === 'string' && body.name.trim() ? body.name.trim() : profile.name,
      phone: text(body.phone, profile.phone),
      quartier: text(body.quartier, profile.quartier),
      address: text(body.address, profile.address),
      locale: typeof body.locale === 'string' ? body.locale : profile.locale,
      photoUrl: body.removePhoto
        ? null
        : typeof body.photoKey === 'string'
          ? `/api/${body.photoKey}`
          : profile.photoUrl,
      donorCategory:
        typeof body.donorCategory === 'string' ? body.donorCategory : profile.donorCategory,
      ...(typeof body.geolocationConsent === 'boolean' && {
        geolocationConsent: body.geolocationConsent,
        geolocationConsentAt: body.geolocationConsent
          ? (profile.geolocationConsentAt ?? new Date().toISOString())
          : null,
      }),
    };
    return HttpResponse.json(profile);
  }),

  http.post('/api/users/me/photo', async ({ request }) => {
    const file = (await request.formData()).get('file');
    if (!(file instanceof File) || !['image/jpeg', 'image/png', 'image/webp'].includes(file.type)) {
      return error(400, 'INVALID_IMAGE', 'Format non pris en charge', '/api/users/me/photo');
    }
    const key = `photos/${profile.id}/${crypto.randomUUID()}.jpg`;
    return HttpResponse.json({ photoKey: key, photoUrl: `/api/${key}` }, { status: 201 });
  }),

  /**
   * Impact simulé (US-27). Base : 12 kg déjà sauvés ; la collecte simulée du don 1001 (5 kg) s'y ajoute en direct,
   * comme dans le scénario de démo : +5 kg, +10 repas, +12,5 kg de CO2.
   */
  http.get('/api/me/stats', () => {
    const kg = 12 + (collect.collected ? 5 : 0);
    const now = new Date();
    const monthlyKg = Array.from({ length: 6 }, (_, i) => {
      const d = new Date(Date.UTC(now.getUTCFullYear(), now.getUTCMonth() - (5 - i), 1));
      const month = `${d.getUTCFullYear()}-${String(d.getUTCMonth() + 1).padStart(2, '0')}`;
      return { month, kg: i === 5 ? (collect.collected ? 9 : 4) : i === 4 ? 8 : 0 };
    });
    return HttpResponse.json({
      points: 120,
      totalKg: kg,
      donationsCount: collect.collected ? 3 : 2,
      mealsEstimate: kg * 2,
      co2SavedKg: kg * 2.5,
      noShowCount: 1,
      noShowLimit: 3,
      badges: [],
      monthlyKg,
    });
  }),

  /**
   * Classement du mois simulé (US-26). Mois en cours : cinq comptes (le vôtre au rang 4, « Restaurant Al Baraka ») ;
   * le mois précédent : un seul ; tout autre mois : vide. Un mois futur ou un quartier inconnu donne 400.
   */
  http.get('/api/leaderboard', ({ request }) => {
    const quartiers = QUARTIERS;
    const url = new URL(request.url);
    const scope = url.searchParams.get('scope') ?? 'global';
    const now = new Date();
    const pad = (n: number) => String(n).padStart(2, '0');
    const current = `${now.getUTCFullYear()}-${pad(now.getUTCMonth() + 1)}`;
    const previousDate = new Date(Date.UTC(now.getUTCFullYear(), now.getUTCMonth() - 1, 1));
    const previous = `${previousDate.getUTCFullYear()}-${pad(previousDate.getUTCMonth() + 1)}`;
    const month = url.searchParams.get('month') ?? current;
    if (month > current || (scope !== 'global' && !quartiers.includes(scope))) {
      return HttpResponse.json(
        { code: 'VALIDATION_ERROR', message: 'Paramètre invalide' },
        { status: 400 },
      );
    }
    const all =
      month === current
        ? [
            { name: 'Boulangerie Guéliz', quartier: 'Guéliz', type: 'DONOR', points: 120 },
            { name: 'Association Al Amal', quartier: 'Massira', type: 'ASSOCIATION', points: 95 },
            { name: 'Restaurant Médina', quartier: 'Médina', type: 'DONOR', points: 80 },
            { name: 'Restaurant Al Baraka', quartier: 'Guéliz', type: 'DONOR', points: 60 },
            { name: 'Traiteur Daoudiate', quartier: 'Daoudiate', type: 'DONOR', points: 25 },
          ]
        : month === previous
          ? [{ name: 'Boulangerie Guéliz', quartier: 'Guéliz', type: 'DONOR', points: 200 }]
          : [];
    const kept = all.filter((e) => scope === 'global' || e.quartier === scope);
    const entries = kept.map((e, i) => ({
      ...e,
      rank: i + 1,
      me: e.name === 'Restaurant Al Baraka',
    }));
    return HttpResponse.json({
      scope,
      month,
      entries,
      me: entries.find((e) => e.me) ?? null,
      quartiers,
    });
  }),

  http.get('/api/admin/stats', ({ request }) => {
    const url = new URL(request.url);
    const to = url.searchParams.get('to') ?? new Date().toISOString().slice(0, 10);
    const from = url.searchParams.get('from') ?? to;
    const days: { date: string; donations: number; kg: number }[] = [];
    for (
      let d = new Date(`${from}T00:00:00Z`);
      d <= new Date(`${to}T00:00:00Z`);
      d.setUTCDate(d.getUTCDate() + 1)
    ) {
      days.push({ date: d.toISOString().slice(0, 10), donations: 2, kg: 5 });
    }
    return HttpResponse.json({
      from,
      to,
      donationsCount: 40,
      collectedCount: 28,
      totalKg: 140,
      mealsEstimate: 280,
      co2SavedKg: 350,
      activeUsers: 19,
      collectionRate: 0.8,
      averageReservationToCollectMinutes: 22.4,
      pendingAssociations: 2,
      openReports: 1,
      perDay: days,
      topDonors: [
        { name: 'Restaurant Al Baraka', kg: 60, donationsCount: 12 },
        { name: 'Boulangerie Atlas', kg: 35.5, donationsCount: 9 },
      ],
      // Activité par quartier du donateur : 8 quartiers, donc 5 parts nommées + « Autres quartiers »
      perQuartier: [
        { quartier: 'Guéliz', donations: 12, kg: 48 },
        { quartier: 'Médina', donations: 8, kg: 30.5 },
        { quartier: null, donations: 6, kg: 20 },
        { quartier: 'Agdal', donations: 5, kg: 18 },
        { quartier: 'Hivernage', donations: 4, kg: 12 },
        { quartier: 'Massira', donations: 2, kg: 6 },
        { quartier: 'Targa', donations: 2, kg: 4.5 },
        { quartier: 'Daoudiate', donations: 1, kg: 1 },
      ],
    });
  }),

  http.get('/api/public/impact', () =>
    HttpResponse.json({
      totalKg: 1240,
      mealsEstimate: 2480,
      co2SavedKg: 3100,
      donationsCount: 310,
    }),
  ),

  http.get('/api/public/latest-donations', () =>
    HttpResponse.json([
      {
        title: 'Couscous du vendredi',
        type: 'PLAT',
        quartier: 'Guéliz',
        createdAt: '2026-12-18T09:30:00Z',
      },
      {
        title: 'Pains de la veille',
        type: 'PAIN',
        quartier: 'Médina',
        createdAt: '2026-12-18T07:10:00Z',
      },
      { title: 'Cageots de fruits', type: 'FRUIT', createdAt: '2026-12-17T16:45:00Z' },
    ]),
  ),

  http.post('/api/reservations/:id/dispute', async ({ params, request }) => {
    if (params.id !== DISPUTE_RESERVATION_ID) {
      return error(409, 'DISPUTE_NOT_ALLOWED', 'DISPUTE_NOT_ALLOWED', request.url);
    }
    if (dispute.status !== null) {
      return error(409, 'DISPUTE_ALREADY_FILED', 'DISPUTE_ALREADY_FILED', request.url);
    }
    lastDisputeBody = (await request.json()) as Record<string, unknown>;
    dispute = { status: 'PENDING', reason: (lastDisputeBody.reason as string | null) ?? null };
    return new HttpResponse(null, { status: 204 });
  }),

  http.post('/api/reservations/:id/dispute/respond', async ({ request }) => {
    if (dispute.status !== 'PENDING') {
      return error(409, 'NO_PENDING_DISPUTE', 'NO_PENDING_DISPUTE', request.url);
    }
    const { confirm } = (await request.json()) as { confirm: boolean };
    lastDisputeAnswer = { by: 'DONOR', value: confirm };
    dispute = { ...dispute, status: confirm ? 'ACCEPTED' : 'REJECTED' };
    return new HttpResponse(null, { status: 204 });
  }),

  http.get('/api/admin/disputes', () => {
    const content =
      dispute.status === 'PENDING'
        ? [
            {
              reservationId: DISPUTE_RESERVATION_ID,
              donationId: DISPUTE_DONATION_ID,
              donationTitle: 'Viennoiseries',
              donorName: 'Boulangerie Atlas',
              associationId: '00000000-0000-0000-0000-000000000401',
              associationName: 'Association Al Amal',
              reason: dispute.reason,
              disputedAt: inMinutes(-30),
              expiresAt: inMinutes(-885),
            },
          ]
        : [];
    return HttpResponse.json({
      content,
      page: 0,
      size: 20,
      totalElements: content.length,
      totalPages: content.length === 0 ? 0 : 1,
    });
  }),

  http.post('/api/admin/disputes/:id/resolve', async ({ request }) => {
    if (dispute.status !== 'PENDING') {
      return error(409, 'NO_PENDING_DISPUTE', 'NO_PENDING_DISPUTE', request.url);
    }
    const { accept } = (await request.json()) as { accept: boolean };
    lastDisputeAnswer = { by: 'ADMIN', value: accept };
    dispute = { ...dispute, status: accept ? 'ACCEPTED' : 'REJECTED' };
    return new HttpResponse(null, { status: 204 });
  }),

  http.get('/api/me/donations', () => {
    const reservedId = '00000000-0000-0000-0000-000000002001';
    const reservation = reservations.find((r) => r.id === reservedId);
    const open = Boolean(reservation) && reservation?.status === 'ACTIVE' && !collect.collected;
    const content = [
      {
        id: '00000000-0000-0000-0000-000000001001',
        title: 'Couscous du restaurant',
        type: 'PLAT',
        quantity: 20,
        weightKg: 10,
        expireAt: inHours(0.5),
        status: collect.collected ? 'COLLECTED' : open ? 'RESERVED' : 'AVAILABLE',
        createdAt: new Date().toISOString(),
        ...(open && reservation
          ? {
              reservationId: reservation.id,
              reservationExpiresAt: reservation.expiresAt,
              associationName: 'Association Al Amal',
            }
          : {}),
      },
      {
        id: BREAD_ID,
        title: bread.title,
        type: 'PAIN',
        quantity: bread.quantity,
        weightKg: 8,
        expireAt: bread.expireAt,
        status: bread.cancelled ? 'CANCELLED' : 'AVAILABLE',
        createdAt: new Date().toISOString(),
        storage: bread.storage,
        allergens: bread.allergens,
      },
    ];
    // Le don « Viennoiseries » n'apparaît chez le donateur qu'une fois la réclamation déposée.
    if (dispute.status !== null) {
      content.push({
        id: DISPUTE_DONATION_ID,
        title: 'Viennoiseries',
        type: 'PAIN',
        quantity: 12,
        weightKg: 3,
        expireAt: inHours(-14),
        status: dispute.status === 'ACCEPTED' ? 'COLLECTED' : 'EXPIRED',
        createdAt: new Date().toISOString(),
        ...(dispute.status === 'PENDING'
          ? {
              disputeReservationId: DISPUTE_RESERVATION_ID,
              disputeAssociationName: 'Association Al Amal',
              disputeReason: dispute.reason ?? undefined,
            }
          : {}),
      } as (typeof content)[number]);
    }
    return HttpResponse.json({
      content,
      page: 0,
      size: 20,
      totalElements: content.length,
      totalPages: 1,
    });
  }),

  /** « Mes collectes » de l'association (US-14) : une collecte confirmée, une réservation active, une libérée. */
  http.get('/api/me/reservations', ({ request }) => {
    const url = new URL(request.url);
    const page = Number(url.searchParams.get('page') ?? 0);
    const size = Number(url.searchParams.get('size') ?? 20);
    const content = [
      {
        id: '00000000-0000-0000-0000-000000002001',
        donationId: '00000000-0000-0000-0000-000000001001',
        donationTitle: 'Couscous du restaurant',
        donorName: 'Restaurant Al Baraka',
        weightKg: 10,
        status: 'ACTIVE',
        reservedAt: inMinutes(-5),
        expiresAt: inMinutes(10),
        collectedAt: null,
      },
      {
        id: '00000000-0000-0000-0000-000000002002',
        donationId: '00000000-0000-0000-0000-000000001003',
        donationTitle: 'Légumes du marché',
        donorName: 'Marché Guéliz',
        weightKg: 6,
        status: 'COLLECTED',
        reservedAt: inMinutes(-300),
        expiresAt: inMinutes(-285),
        collectedAt: inMinutes(-290),
      },
      {
        id: '00000000-0000-0000-0000-000000002003',
        donationId: '00000000-0000-0000-0000-000000001004',
        donationTitle: 'Viennoiseries',
        donorName: 'Boulangerie Atlas',
        weightKg: 3,
        status: dispute.status === 'ACCEPTED' ? 'COLLECTED' : 'RELEASED',
        reservedAt: inMinutes(-900),
        expiresAt: inMinutes(-885),
        collectedAt: dispute.status === 'ACCEPTED' ? inMinutes(-1) : null,
        disputeStatus: dispute.status,
        canDispute: dispute.status === null,
      },
    ];
    return HttpResponse.json({
      content: content.slice(page * size, page * size + size),
      page,
      size,
      totalElements: content.length,
      totalPages: Math.ceil(content.length / size),
    });
  }),

  /** Modifier un don (US-12) : seul « Pain du jour » est disponible ; le don 1001 est réservé (409). */
  http.put('/api/donations/:id', async ({ params, request }) => {
    const path = new URL(request.url).pathname;
    if (params.id !== BREAD_ID) {
      return error(
        409,
        'DONATION_NOT_EDITABLE',
        "Don réservé : annulez d'abord la réservation",
        path,
      );
    }
    if (bread.cancelled) {
      return error(409, 'DONATION_NOT_EDITABLE', 'Don non modifiable (statut CANCELLED)', path);
    }
    const body = (await request.json()) as {
      title: string;
      quantity: number;
      expireAt: string;
      storage?: string;
      allergens?: string[];
    };
    lastUpdateDonationBody = body;
    // Même règle que le serveur : champ absent = inchangé, liste d'allergènes vide = tous retirés.
    bread = {
      ...bread,
      title: body.title.trim(),
      quantity: body.quantity,
      expireAt: body.expireAt,
      storage: body.storage ?? bread.storage,
      allergens: body.allergens ?? bread.allergens,
    };
    return HttpResponse.json({
      id: BREAD_ID,
      title: bread.title,
      type: 'PAIN',
      quantity: bread.quantity,
      weightKg: 8,
      expireAt: bread.expireAt,
      status: 'AVAILABLE',
      createdAt: new Date().toISOString(),
    });
  }),

  /** Annuler un don (US-12) : mêmes règles. */
  http.delete('/api/donations/:id', ({ params, request }) => {
    const path = new URL(request.url).pathname;
    if (params.id !== BREAD_ID || bread.cancelled) {
      return error(409, 'DONATION_NOT_EDITABLE', 'Don non modifiable', path);
    }
    bread = { ...bread, cancelled: true };
    return new HttpResponse(null, { status: 204 });
  }),

  /** QR de la réservation (US-19) : un PNG de 1×1 pixel suffit aux tests, c'est le jeton qui compte. */
  http.get('/api/reservations/:id/qr', ({ params, request }) => {
    const path = new URL(request.url).pathname;
    const found = reservations.find((r) => r.id === params.id);
    if (!found) return error(404, 'RESERVATION_NOT_FOUND', 'RESERVATION_NOT_FOUND', path);
    if (!isActive(found) || collect.collected) {
      return error(409, 'RESERVATION_NOT_ACTIVE', "Cette réservation n'est plus active", path);
    }
    return new HttpResponse(
      Uint8Array.from(atob(PIXEL_PNG), (c) => c.charCodeAt(0)),
      {
        headers: { 'Content-Type': 'image/png' },
      },
    );
  }),

  http.post('/api/reservations/:id/collect', async ({ params, request }) => {
    const path = new URL(request.url).pathname;
    const body = (await request.json()) as { code?: string; qrToken?: string };
    const found = reservations.find((r) => r.id === params.id);
    if (!found) return error(404, 'RESERVATION_NOT_FOUND', 'RESERVATION_NOT_FOUND', path);
    if (collect.collected) {
      return error(409, 'RESERVATION_NOT_ACTIVE', "Cette réservation n'est plus active", path);
    }
    if (collect.lockedUntil !== null && collect.lockedUntil > Date.now()) {
      return error(429, 'PICKUP_CODE_LOCKED', 'Trop de codes faux', path, {
        lockedUntil: new Date(collect.lockedUntil).toISOString(),
      });
    }
    const byQr = body.qrToken !== undefined;
    if (byQr ? body.qrToken !== mockQrToken(found.id) : body.code !== '482915') {
      const code = byQr ? 'INVALID_QR_TOKEN' : 'INVALID_PICKUP_CODE';
      collect.failed += 1;
      if (collect.failed >= MAX_FAILED_CODES) {
        collect.failed = 0;
        collect.lockedUntil = Date.now() + 5 * 60_000;
        return error(422, code, 'Essai incorrect', path, {
          attemptsLeft: 0,
          lockedUntil: new Date(collect.lockedUntil).toISOString(),
        });
      }
      return error(422, code, 'Essai incorrect', path, {
        attemptsLeft: MAX_FAILED_CODES - collect.failed,
      });
    }
    collect.collected = true;
    return HttpResponse.json({
      reservationId: found.id,
      weightKg: 10,
      pointsDonor: 100, // poids × 10
      pointsAssociation: 50, // poids × 5
    });
  }),

  /** Notifications de l'utilisateur connecté (US-23), plus récentes d'abord ; l'état lu/non lu est conservé. */
  http.get('/api/notifications', ({ request }) => {
    const url = new URL(request.url);
    const page = Number(url.searchParams.get('page') ?? 0);
    const size = Number(url.searchParams.get('size') ?? 20);
    const content = notifications.slice(page * size, page * size + size);
    return HttpResponse.json({
      content,
      page,
      size,
      totalElements: notifications.length,
      totalPages: Math.ceil(notifications.length / size),
    });
  }),

  http.get('/api/notifications/unread-count', () =>
    HttpResponse.json({ count: notifications.filter((n) => !n.read).length }),
  ),

  http.patch('/api/notifications/read-all', () => {
    notifications.forEach((n) => (n.read = true));
    return new HttpResponse(null, { status: 204 });
  }),

  http.patch('/api/notifications/:id/read', ({ params, request }) => {
    const found = notifications.find((n) => n.id === params.id);
    if (!found) {
      return error(
        404,
        'NOTIFICATION_NOT_FOUND',
        'NOTIFICATION_NOT_FOUND',
        new URL(request.url).pathname,
      );
    }
    found.read = true;
    return new HttpResponse(null, { status: 204 });
  }),

  /** Photo d'un don (US-08) : le vrai serveur réencode ; ici on valide juste le type annoncé. */
  http.post('/api/donations/photo', async ({ request }) => {
    const file = (await request.formData()).get('file');
    if (!(file instanceof File) || !['image/jpeg', 'image/png', 'image/webp'].includes(file.type)) {
      return error(
        400,
        'INVALID_IMAGE',
        'Format non pris en charge (JPEG, PNG ou WebP)',
        '/api/donations/photo',
      );
    }
    const key = `photos/00000000-0000-4000-8000-000000000001/${crypto.randomUUID()}.jpg`;
    return HttpResponse.json({ photoKey: key, photoUrl: `/api/${key}` }, { status: 201 });
  }),

  http.post('/api/donations', async ({ request }) => {
    const body = (await request.json()) as {
      title: string;
      type?: string;
      quantity: number;
      expireAt: string;
    };
    lastCreateDonationBody = body;
    return HttpResponse.json(
      {
        id: crypto.randomUUID(),
        title: body.title,
        type: body.type ?? 'AUTRE',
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
