import { http, HttpResponse } from 'msw';

/** Données simulées tant que le backend n'est pas branché (npm run dev:mock). Suit docs/api/openapi.yaml. */
const error = (status: number, code: string, message: string, path: string) =>
  HttpResponse.json(
    { timestamp: new Date().toISOString(), status, code, message, path },
    { status },
  );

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

  http.post('/api/auth/logout', () => new HttpResponse(null, { status: 204 })),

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
