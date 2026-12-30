import { defineConfig, devices } from '@playwright/test';

/**
 * Tests E2E des 5 scénarios de la démo (CDC sections 17 et 19). Ils parlent à une vraie pile (frontend, core-service,
 * notification-service, Kafka, PostgreSQL) lancée en profil demo :
 *   make demo            puis   npm run e2e                         (pile locale, http://localhost:8088)
 *   E2E_BASE_URL=https://... npm run e2e                           (URL déployée)
 * Les scénarios s'enchaînent sur les mêmes données : un seul worker, dans l'ordre.
 */
export default defineConfig({
  testDir: './e2e',
  fullyParallel: false,
  workers: 1,
  retries: 0,
  // Le scénario 5 attend la fin de la réservation (1 minute en profil demo) : il fixe son propre délai.
  timeout: 90_000,
  expect: { timeout: 10_000 },
  reporter: process.env.CI ? [['list'], ['html', { open: 'never' }]] : 'list',
  use: {
    ...devices['Desktop Chrome'],
    baseURL: process.env.E2E_BASE_URL ?? 'http://localhost:8088',
    locale: 'fr-FR',
    timezoneId: 'Africa/Casablanca',
    trace: 'retain-on-failure',
    screenshot: 'only-on-failure',
    video: 'retain-on-failure',
  },
});
