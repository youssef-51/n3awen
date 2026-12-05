import { afterEach, describe, expect, it, vi } from 'vitest';
import { http as mswHttp, HttpResponse } from 'msw';
import { server } from '../../mocks/server';
import { http } from '../api/http';
import { resetServerClock, serverNow, syncServerClock } from './serverClock';

afterEach(() => {
  resetServerClock();
  vi.useRealTimers();
});

describe('serverClock', () => {
  it('sans information du serveur, suit l’horloge du téléphone', () => {
    expect(Math.abs(serverNow() - Date.now())).toBeLessThan(5);
  });

  it('compare l’heure du serveur au milieu de l’aller-retour', () => {
    // requête partie à t=1000, réponse reçue à t=1200 : le serveur a répondu vers t=1100 (son heure : 5100)
    syncServerClock('5100', 1000, 1200);
    vi.useFakeTimers();
    vi.setSystemTime(2000);
    expect(serverNow()).toBe(2000 + 4000);
  });

  it('ignore un en-tête absent ou invalide', () => {
    syncServerClock('5100', 1000, 1200);
    syncServerClock(undefined, 0, 0);
    syncServerClock('pas un nombre', 0, 0);
    vi.useFakeTimers();
    vi.setSystemTime(2000);
    expect(serverNow()).toBe(6000);
  });

  it('se cale sur X-Server-Time dès qu’une réponse arrive, téléphone en avance d’une heure', async () => {
    const phoneIsOneHourAhead = Date.now() + 3_600_000;
    vi.spyOn(Date, 'now').mockImplementation(() => phoneIsOneHourAhead);
    const serverTime = phoneIsOneHourAhead - 3_600_000;
    server.use(
      mswHttp.get('/api/ping', () =>
        HttpResponse.json({}, { headers: { 'X-Server-Time': String(serverTime) } }),
      ),
    );

    await http.get('/ping');

    expect(Math.abs(serverNow() - serverTime)).toBeLessThan(50);
    vi.restoreAllMocks();
  });

  it('se cale aussi sur une réponse d’erreur', async () => {
    const serverTime = Date.now() - 120_000;
    server.use(
      mswHttp.get('/api/boom', () =>
        HttpResponse.json(
          { code: 'RESERVATION_EXPIRED' },
          {
            status: 409,
            headers: { 'X-Server-Time': String(serverTime) },
          },
        ),
      ),
    );

    await expect(http.get('/boom')).rejects.toBeTruthy();

    expect(Math.abs(serverNow() - serverTime)).toBeLessThan(500);
  });
});
