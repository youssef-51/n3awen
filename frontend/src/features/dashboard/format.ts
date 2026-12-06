/** Nombre au format de la langue courante (séparateurs, chiffres), sans décimales superflues. */
export function formatNumber(value: number, locale: string, maxDecimals = 1) {
  return new Intl.NumberFormat(locale, { maximumFractionDigits: maxDecimals }).format(value);
}

/** « 2026-12 » -> « déc. 2026 » (ou l'équivalent arabe). Le mois est en UTC, comme sur le serveur. */
export function formatMonth(month: string, locale: string) {
  const [year, m] = month.split('-').map(Number);
  return new Intl.DateTimeFormat(locale, {
    month: 'short',
    year: '2-digit',
    timeZone: 'UTC',
  }).format(new Date(Date.UTC(year, m - 1, 1)));
}

/** « 2026-12-05 » -> « 5 déc. » */
export function formatDay(date: string, locale: string) {
  const [year, m, d] = date.split('-').map(Number);
  return new Intl.DateTimeFormat(locale, {
    day: 'numeric',
    month: 'short',
    timeZone: 'UTC',
  }).format(new Date(Date.UTC(year, m - 1, d)));
}

/** Date locale au format AAAA-MM-JJ, pour les champs <input type="date"> et l'API. */
export function toIsoDay(date: Date) {
  const pad = (n: number) => String(n).padStart(2, '0');
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}`;
}
