import type { TFunction } from 'i18next';

const LOCALES: Record<string, string> = { fr: 'fr-FR', ar: 'ar-MA' };

/**
 * Distance lisible : mètres arrondis à 10 m sous 1 km (« 800 m »), sinon kilomètres avec une décimale
 * (« 3,3 km »). Même règle que le serveur (DistanceFormatter), dans la langue de l'interface.
 */
export function formatDistance(meters: number, language: string, t: TFunction): string {
  const locale = LOCALES[language] ?? LOCALES.fr;
  if (meters < 1000) {
    const rounded = Math.max(10, Math.round(meters / 10) * 10);
    if (rounded < 1000) {
      return t('notifications.meters', { value: new Intl.NumberFormat(locale).format(rounded) });
    }
  }
  const km = new Intl.NumberFormat(locale, { maximumFractionDigits: 1 }).format(meters / 1000);
  return t('notifications.kilometers', { value: km });
}
