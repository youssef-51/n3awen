import '@testing-library/jest-dom/vitest';
import { afterAll, afterEach, beforeAll } from 'vitest';
import { server } from '../mocks/server';
import { resetMockData } from '../mocks/handlers';

beforeAll(() => server.listen({ onUnhandledRequest: 'error' }));
afterEach(() => {
  server.resetHandlers();
  resetMockData();
});
afterAll(() => server.close());

// jsdom n'a pas ResizeObserver, dont Recharts a besoin pour dimensionner ses graphiques.
class ResizeObserverStub {
  observe() {}
  unobserve() {}
  disconnect() {}
}
globalThis.ResizeObserver ??= ResizeObserverStub;

// jsdom ne sait pas fabriquer d'URL locale pour un blob : le QR code de la réservation en a besoin.
URL.createObjectURL ??= () => 'blob:test-qr';
URL.revokeObjectURL ??= () => undefined;
