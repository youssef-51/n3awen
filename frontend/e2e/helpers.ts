import { expect, type Locator, type Page } from '@playwright/test';

/** Comptes du profil demo (core-service/src/main/resources/db/demo/V1000__demo_data.sql). */
export const PASSWORD = 'Demo1234!';
export const ACCOUNTS = {
  donor: 'boulangerie@demo.ma',
  amal: 'amal@demo.ma',
  tadamoun: 'tadamoun@demo.ma',
  alkhayr: 'alkhayr@demo.ma',
  admin: 'admin@n3awen.ma',
} as const;

/** Durée d'une réservation du profil demo, en secondes (application-demo.yml : 1 minute). */
export const RESERVATION_TTL_S = Number(process.env.E2E_RESERVATION_TTL_S ?? 60);
/** CDC : une association à moins de 5 km est notifiée en moins de 2 secondes. */
export const NOTIFY_MAX_MS = Number(process.env.E2E_NOTIFY_MS ?? 2000);
/** CDC : un don se publie en moins de 30 secondes. */
export const PUBLISH_MAX_MS = 30_000;

/** Le menu de l'utilisateur connecté (la session vit en mémoire : on navigue par les liens, jamais par page.goto). */
export const menu = (page: Page) => page.getByRole('navigation', { name: 'Menu principal' });

export async function goTo(page: Page, label: string) {
  await menu(page).getByRole('link', { name: label, exact: true }).click();
}

/** Connexion par l'écran de login. Pour une association, attend la carte des dons et la connexion temps réel. */
export async function login(page: Page, email: string) {
  // L'administrateur n'a pas de notifications en direct : pas de WebSocket à attendre (la promesse resterait
  // en attente puis échouerait à la fermeture du navigateur).
  const expectsSocket = email !== ACCOUNTS.admin;
  const socket = expectsSocket
    ? page.waitForEvent('websocket', {
        predicate: (ws) => ws.url().includes('/ws'),
        timeout: 20_000,
      })
    : null;
  await page.goto('/login');
  await page.getByLabel('Adresse email').fill(email);
  await page.getByLabel('Mot de passe').fill(PASSWORD);
  await page.getByRole('button', { name: 'Se connecter' }).click();
  await expect(menu(page)).toBeVisible();
  // Les notifications arrivent par WebSocket : on ne publie rien avant que la connexion soit ouverte.
  if (socket) {
    await socket;
    // Laisse la poignée de main STOMP se terminer (abonnement aux sujets)
    await page.waitForTimeout(1500);
  }
}

/** Alertes en direct (bas de l'écran). */
export const toasts = (page: Page) => page.getByRole('list', { name: 'Notifications' });

/** Liste des dons de la carte (association). */
export const mapList = (page: Page) => page.getByRole('list', { name: 'Dons près de vous' });

/** Date locale du navigateur dans {@code hours} heures, au format d'un champ datetime-local. */
export async function localInput(page: Page, hours: number) {
  return page.evaluate((h) => {
    const d = new Date(Date.now() + h * 3_600_000);
    const p = (n: number) => String(n).padStart(2, '0');
    return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())}T${p(d.getHours())}:${p(d.getMinutes())}`;
  }, hours);
}

/**
 * Remplit « Poster un don » avec les 3 champs obligatoires et la certification d'hygiène, puis publie.
 * Renvoie le moment du clic (pour mesurer la notification) et attend la confirmation.
 */
export async function publishDonation(page: Page, title: string, quantity: number) {
  await goTo(page, 'Poster un don');
  await page.getByLabel('Titre').fill(title);
  await page.getByLabel('Quantité (portions ou unités)').fill(String(quantity));
  await page.getByLabel('À récupérer avant').fill(await localInput(page, 4));
  await page.getByLabel(/Je certifie que ces produits/).check();
  const clickedAt = Date.now();
  await page.getByRole('button', { name: 'Publier le don' }).click();
  await expect(page.getByRole('status').filter({ hasText: 'Don publié' })).toBeVisible();
  return clickedAt;
}

/** « 0:58 » -> 58 */
export function secondsOf(timer: string) {
  const [minutes, seconds] = timer.trim().split(':').map(Number);
  return (minutes ?? 0) * 60 + (seconds ?? 0);
}

/** Nombre affiché à la française (« 1 234,5 ») -> 1234.5 */
export function numberOf(text: string) {
  return Number(text.replace(/[^\d,.-]/g, '').replace(',', '.'));
}

/** Valeur d'une tuile du tableau de bord, repérée par son libellé (la valeur est le paragraphe qui précède). */
export function stat(page: Page, label: string): Locator {
  return page.getByText(label, { exact: true }).locator('xpath=preceding-sibling::p[1]');
}

export async function statValue(page: Page, label: string) {
  return numberOf((await stat(page, label).textContent()) ?? '');
}

/** La carte d'un don dans « Mes dons » du donateur. */
export const donorCard = (page: Page, title: string) =>
  page.locator('li', { has: page.getByRole('heading', { name: title }) });
