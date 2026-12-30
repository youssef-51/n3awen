import { expect, test, type Browser, type BrowserContext, type Page } from '@playwright/test';
import {
  ACCOUNTS,
  NOTIFY_MAX_MS,
  PUBLISH_MAX_MS,
  RESERVATION_TTL_S,
  donorCard,
  goTo,
  login,
  mapList,
  publishDonation,
  secondsOf,
  statValue,
  toasts,
} from './helpers';

/**
 * Les 5 scénarios de la démo (CDC section 17), joués sur 2 navigateurs : le donateur (Boulangerie Guéliz) et
 * l'association (Amal), plus deux observateurs : Tadamoun (une autre association) et Al Khayr (celle qui ne vient pas).
 * Chaque exécution publie ses propres dons (titre unique) : on peut relancer sans nettoyer la base.
 */
test.describe.configure({ mode: 'serial' });

const RUN = Date.now();
const TITLE = `Couscous E2E ${RUN}`;
const TITLE_NO_SHOW = `Pain E2E ${RUN}`;

let donorContext: BrowserContext;
let amalContext: BrowserContext;
let tadamounContext: BrowserContext;
let alkhayrContext: BrowserContext;
let donor: Page;
let donorDashboard: Page;
let amal: Page;
let tadamoun: Page;
let alkhayr: Page;

let notifiedAfterMs = 0;
let pickupCode = '';
let amalCountdown = 0;
let pointsBefore = { donor: 0, amal: 0 };
let kgBefore = { donor: 0, amal: 0 };

async function newUser(browser: Browser, email: string) {
  const context = await browser.newContext();
  const page = await context.newPage();
  await login(page, email);
  return { context, page };
}

test.beforeAll(async ({ browser }) => {
  const d = await newUser(browser, ACCOUNTS.donor);
  const a = await newUser(browser, ACCOUNTS.amal);
  const t = await newUser(browser, ACCOUNTS.tadamoun);
  const k = await newUser(browser, ACCOUNTS.alkhayr);
  ({ context: donorContext, page: donor } = d);
  ({ context: amalContext, page: amal } = a);
  ({ context: tadamounContext, page: tadamoun } = t);
  ({ context: alkhayrContext, page: alkhayr } = k);

  // Le tableau de bord du donateur reste ouvert dans un 2e onglet (même navigateur) : il doit bouger en direct.
  donorDashboard = await donorContext.newPage();
  await login(donorDashboard, ACCOUNTS.donor);
  await goTo(donorDashboard, 'Tableau de bord');

  // Les cartes des associations sont ouvertes avant la publication : elles ne seront jamais rechargées.
  for (const page of [amal, tadamoun, alkhayr]) {
    await expect(page.getByRole('heading', { name: 'Dons près de vous' })).toBeVisible();
    await page.evaluate(() => {
      (window as unknown as { __e2eNoReload: boolean }).__e2eNoReload = true;
    });
  }
});

test.afterAll(async ({ browser }) => {
  // Remise en état, au mieux : annule le don du scénario 5 et lève un éventuel blocage d'Al Khayr
  // (3 non-collectes), pour que la prochaine exécution reparte propre.
  try {
    await goTo(donor, 'Mes dons');
    const card = donorCard(donor, TITLE_NO_SHOW);
    if (await card.getByRole('button', { name: 'Annuler ce don' }).isVisible()) {
      await card.getByRole('button', { name: 'Annuler ce don' }).click();
      await card.getByRole('button', { name: 'Oui, annuler le don' }).click();
    }
  } catch {
    /* nettoyage facultatif */
  }
  try {
    const admin = await newUser(browser, ACCOUNTS.admin);
    await goTo(admin.page, 'Blocages');
    const row = admin.page.locator('li', { hasText: 'Association Al Khayr' });
    if (await row.getByRole('button', { name: 'Lever le blocage' }).isVisible()) {
      await row.getByRole('button', { name: 'Lever le blocage' }).click();
    }
    await admin.context.close();
  } catch {
    /* nettoyage facultatif */
  }
  await Promise.all(
    [donorContext, amalContext, tadamounContext, alkhayrContext].map((c) => c.close()),
  );
});

test('1. Le donateur publie un don en moins de 30 secondes, avec 3 champs obligatoires', async () => {
  await goTo(donor, 'Poster un don');
  // Les 3 champs obligatoires et la certification : sans eux, rien ne part
  await donor.getByRole('button', { name: 'Publier le don' }).click();
  await expect(donor.getByRole('alert').first()).toBeVisible();
  await expect(donor.getByRole('status').filter({ hasText: 'Don publié' })).toHaveCount(0);

  // Mesure de bout en bout : de l'ouverture du formulaire à la confirmation
  const startedAt = Date.now();
  const clickedAt = await publishDonation(donor, TITLE, 10);
  const total = Date.now() - startedAt;
  test.info().annotations.push({ type: 'publication (ms)', description: String(total) });
  expect(total, `publication : ${total} ms`).toBeLessThan(PUBLISH_MAX_MS);

  // Départ de la mesure du scénario 2 : le clic sur « Publier le don »
  const toast = toasts(amal).getByText(TITLE, { exact: false });
  await expect(toast).toBeVisible({ timeout: 15_000 });
  notifiedAfterMs = Date.now() - clickedAt;
});

test('2. Une association à moins de 5 km est notifiée en moins de 2 secondes, sans rafraîchir', async () => {
  test.info().annotations.push({ type: 'notification (ms)', description: String(notifiedAfterMs) });
  expect(notifiedAfterMs, `notification : ${notifiedAfterMs} ms`).toBeLessThan(NOTIFY_MAX_MS);

  // Sans rafraîchir : la page n'a pas été rechargée, et le don est déjà dans la liste de la carte
  expect(
    await amal.evaluate(() => (window as unknown as { __e2eNoReload?: boolean }).__e2eNoReload),
  ).toBe(true);
  await expect(mapList(amal).getByRole('link', { name: TITLE })).toBeVisible();
  // Une autre association proche le voit aussi
  await expect(mapList(tadamoun).getByRole('link', { name: TITLE })).toBeVisible();
});

test("3. L'association réserve : don bloqué, absent des autres cartes, compte à rebours des deux côtés", async () => {
  await mapList(amal).getByRole('link', { name: TITLE }).click();
  await amal.getByRole('button', { name: 'Réserver' }).click();

  // Côté association : compte à rebours et code de collecte (affiché une seule fois)
  await expect(amal.getByRole('heading', { name: 'Ma réservation' })).toBeVisible();
  const amalTimer = amal.getByRole('timer');
  await expect(amalTimer).toBeVisible();
  pickupCode =
    (
      await amal
        .getByText('Code de collecte', { exact: true })
        .locator('xpath=following-sibling::p[1]')
        .textContent()
    )?.trim() ?? '';
  expect(pickupCode).toMatch(/^\d{6}$/);
  amalCountdown = secondsOf((await amalTimer.textContent()) ?? '');
  expect(amalCountdown).toBeGreaterThan(0);
  expect(amalCountdown).toBeLessThanOrEqual(RESERVATION_TTL_S);

  // Côté donateur : le même compte à rebours apparaît sans recharger
  await goTo(donor, 'Mes dons');
  const card = donorCard(donor, TITLE);
  await expect(card.getByText('Réservé', { exact: true })).toBeVisible();
  const donorTimer = card.getByRole('timer');
  await expect(donorTimer).toBeVisible();
  const donorSeconds = secondsOf((await donorTimer.textContent()) ?? '');
  expect(Math.abs(donorSeconds - amalCountdown)).toBeLessThanOrEqual(5);

  // Don bloqué : les autres associations ne le voient plus, sans recharger
  await expect(mapList(tadamoun).getByRole('link', { name: TITLE })).toHaveCount(0);
  expect(
    await tadamoun.evaluate(() => (window as unknown as { __e2eNoReload?: boolean }).__e2eNoReload),
  ).toBe(true);

  // Les tableaux de bord « avant » du scénario 4 (celui du donateur est déjà ouvert, celui d'Amal s'ouvre maintenant)
  await goTo(amal, 'Tableau de bord');
  kgBefore = {
    donor: await statValue(donorDashboard, 'kg sauvés'),
    amal: await statValue(amal, 'kg sauvés'),
  };
  pointsBefore = {
    donor: await statValue(donorDashboard, 'points'),
    amal: await statValue(amal, 'points'),
  };
});

test('4. Collecte par code : statut COLLECTED, points crédités, tableaux de bord mis à jour en direct', async () => {
  const card = donorCard(donor, TITLE);
  await card.getByLabel('Code de collecte (6 chiffres)').fill(pickupCode);
  await card.getByRole('button', { name: 'Confirmer la collecte' }).click();

  await expect(donor.getByRole('status').filter({ hasText: 'Collecte confirmée' })).toBeVisible();
  await expect(card.getByText('Récupéré', { exact: true })).toBeVisible();

  // 10 portions x 0,5 kg = 5 kg ; 10 points par kg pour le donateur, 5 par kg pour l'association (CDC 14.2)
  // Les deux tableaux de bord étaient déjà ouverts : ils changent sans rechargement.
  await expect
    .poll(() => statValue(donorDashboard, 'kg sauvés'), { timeout: 15_000 })
    .toBe(kgBefore.donor + 5);
  await expect
    .poll(() => statValue(donorDashboard, 'points'), { timeout: 15_000 })
    .toBe(pointsBefore.donor + 50);
  await expect
    .poll(() => statValue(amal, 'kg sauvés'), { timeout: 15_000 })
    .toBe(kgBefore.amal + 5);
  await expect
    .poll(() => statValue(amal, 'points'), { timeout: 15_000 })
    .toBe(pointsBefore.amal + 25);
});

test("5. L'association ne vient pas : à l'échéance, le don redevient disponible", async () => {
  test.setTimeout((RESERVATION_TTL_S + 90) * 1000);

  await goTo(donor, 'Poster un don');
  await publishDonation(donor, TITLE_NO_SHOW, 4);

  // Al Khayr réserve et ne vient pas
  await expect(mapList(alkhayr).getByRole('link', { name: TITLE_NO_SHOW })).toBeVisible({
    timeout: 15_000,
  });
  await mapList(alkhayr).getByRole('link', { name: TITLE_NO_SHOW }).click();
  await alkhayr.getByRole('button', { name: 'Réserver' }).click();
  await expect(alkhayr.getByRole('timer')).toBeVisible();
  const reservedAt = Date.now();

  // Pendant la réservation, le don a disparu de la carte de Tadamoun
  await expect(mapList(tadamoun).getByRole('link', { name: TITLE_NO_SHOW })).toHaveCount(0, {
    timeout: 10_000,
  });

  // À l'échéance (+ la passe de libération, toutes les 15 s), le don revient sur la carte, sans recharger
  const release = (RESERVATION_TTL_S + 45) * 1000;
  await expect(mapList(tadamoun).getByRole('link', { name: TITLE_NO_SHOW })).toBeVisible({
    timeout: release,
  });
  const releasedAfterS = Math.round((Date.now() - reservedAt) / 1000);
  test.info().annotations.push({ type: 'libération (s)', description: String(releasedAfterS) });
  expect(releasedAfterS).toBeGreaterThanOrEqual(RESERVATION_TTL_S - 2);

  // Les deux parties sont prévenues
  await expect(toasts(donor).getByText(/de nouveau disponible/)).toBeVisible({ timeout: 15_000 });
  await expect(toasts(alkhayr).getByText(/expiré sans collecte/)).toBeVisible({ timeout: 15_000 });
});
