import { http as mswHttp, HttpResponse } from 'msw';
import { server } from '../../mocks/server';
import { http } from '../api/http';
import { restoreSession, useSession } from './session';

const tokens = (accessToken: string, role = 'DONOR') => ({
  accessToken,
  expiresInSeconds: 900,
  role,
  status: 'ACTIVE',
});

const unauthorized = () =>
  HttpResponse.json({ code: 'INVALID_TOKEN', message: 'INVALID_TOKEN' }, { status: 401 });

afterEach(() => {
  vi.useRealTimers();
  useSession.getState().signOut();
});

describe('restoreSession', () => {
  it('rétablit la session au démarrage grâce au cookie de refresh token', async () => {
    server.use(mswHttp.post('/api/auth/refresh', () => HttpResponse.json(tokens('jwt-restored'))));

    await restoreSession();

    expect(useSession.getState()).toMatchObject({ accessToken: 'jwt-restored', role: 'DONOR' });
  });

  it("reste déconnecté quand il n'y a pas de cookie valide, sans lever d'erreur", async () => {
    server.use(mswHttp.post('/api/auth/refresh', unauthorized));

    await restoreSession();

    expect(useSession.getState().accessToken).toBeNull();
  });

  it('reste déconnecté quand le serveur est injoignable', async () => {
    server.use(mswHttp.post('/api/auth/refresh', () => HttpResponse.error()));

    await expect(restoreSession()).resolves.toBeUndefined();
    expect(useSession.getState().accessToken).toBeNull();
  });
});

describe('401 sur une requête authentifiée', () => {
  it('renouvelle la session puis rejoue la requête une fois', async () => {
    useSession.getState().signIn(tokens('jwt-old') as never);
    const seen: Array<string | null> = [];
    server.use(
      mswHttp.get('/api/ping', ({ request }) => {
        seen.push(request.headers.get('authorization'));
        return request.headers.get('authorization') === 'Bearer jwt-new'
          ? HttpResponse.json({ ok: true })
          : unauthorized();
      }),
      mswHttp.post('/api/auth/refresh', () => HttpResponse.json(tokens('jwt-new'))),
    );

    const { data } = await http.get('/ping');

    expect(data).toEqual({ ok: true });
    expect(seen).toEqual(['Bearer jwt-old', 'Bearer jwt-new']);
    expect(useSession.getState().accessToken).toBe('jwt-new');
  });

  it('un seul renouvellement pour plusieurs requêtes qui échouent ensemble', async () => {
    useSession.getState().signIn(tokens('jwt-old') as never);
    let refreshes = 0;
    server.use(
      mswHttp.get('/api/ping', ({ request }) =>
        request.headers.get('authorization') === 'Bearer jwt-new'
          ? HttpResponse.json({ ok: true })
          : unauthorized(),
      ),
      mswHttp.post('/api/auth/refresh', async () => {
        refreshes += 1;
        await new Promise((resolve) => setTimeout(resolve, 20));
        return HttpResponse.json(tokens('jwt-new'));
      }),
    );

    const results = await Promise.all([http.get('/ping'), http.get('/ping'), http.get('/ping')]);

    expect(results.map((r) => r.status)).toEqual([200, 200, 200]);
    expect(refreshes).toBe(1);
  });

  it('ferme la session quand le renouvellement est refusé, et rend le 401 à l’appelant', async () => {
    useSession.getState().signIn(tokens('jwt-old') as never);
    server.use(
      mswHttp.get('/api/ping', unauthorized),
      mswHttp.post('/api/auth/refresh', unauthorized),
    );

    await expect(http.get('/ping')).rejects.toMatchObject({ response: { status: 401 } });
    expect(useSession.getState()).toMatchObject({ accessToken: null, role: null });
  });

  it('ne rejoue pas une requête qui échoue encore après le renouvellement', async () => {
    useSession.getState().signIn(tokens('jwt-old') as never);
    let calls = 0;
    server.use(
      mswHttp.get('/api/ping', () => {
        calls += 1;
        return unauthorized();
      }),
      mswHttp.post('/api/auth/refresh', () => HttpResponse.json(tokens('jwt-new'))),
    );

    await expect(http.get('/ping')).rejects.toMatchObject({ response: { status: 401 } });
    expect(calls).toBe(2);
  });

  it('ne tente aucun renouvellement quand personne n’est connecté', async () => {
    let refreshes = 0;
    server.use(
      mswHttp.get('/api/ping', unauthorized),
      mswHttp.post('/api/auth/refresh', () => {
        refreshes += 1;
        return HttpResponse.json(tokens('jwt-new'));
      }),
    );

    await expect(http.get('/ping')).rejects.toMatchObject({ response: { status: 401 } });
    expect(refreshes).toBe(0);
  });

  it('ne rejoue pas un échec de connexion (401 sur /auth/login)', async () => {
    useSession.getState().signIn(tokens('jwt-old') as never);
    let refreshes = 0;
    server.use(
      mswHttp.post('/api/auth/login', unauthorized),
      mswHttp.post('/api/auth/refresh', () => {
        refreshes += 1;
        return HttpResponse.json(tokens('jwt-new'));
      }),
    );

    await expect(http.post('/auth/login', {})).rejects.toMatchObject({ response: { status: 401 } });
    expect(refreshes).toBe(0);
  });
});

describe('renouvellement avant expiration', () => {
  it('renouvelle le jeton quand 80 % de sa durée est écoulée', async () => {
    vi.useFakeTimers({ toFake: ['setTimeout', 'clearTimeout'] });
    let refreshes = 0;
    server.use(
      mswHttp.post('/api/auth/refresh', () => {
        refreshes += 1;
        return HttpResponse.json(tokens('jwt-renewed'));
      }),
    );

    useSession.getState().signIn(tokens('jwt-1') as never);
    await vi.advanceTimersByTimeAsync(719_000);
    expect(refreshes).toBe(0);

    await vi.advanceTimersByTimeAsync(2_000);
    await vi.waitFor(() => expect(useSession.getState().accessToken).toBe('jwt-renewed'));
    expect(refreshes).toBe(1);
  });

  it('ne renouvelle plus après la déconnexion', async () => {
    vi.useFakeTimers({ toFake: ['setTimeout', 'clearTimeout'] });
    let refreshes = 0;
    server.use(
      mswHttp.post('/api/auth/refresh', () => {
        refreshes += 1;
        return HttpResponse.json(tokens('jwt-renewed'));
      }),
    );

    useSession.getState().signIn(tokens('jwt-1') as never);
    useSession.getState().signOut();
    await vi.advanceTimersByTimeAsync(900_000);

    expect(refreshes).toBe(0);
  });
});
