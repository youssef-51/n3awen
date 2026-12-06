import { formatDay, formatMonth, formatNumber, toIsoDay } from './format';

describe('format', () => {
  it('formate les nombres selon la langue sans décimales inutiles', () => {
    expect(formatNumber(12.5, 'fr')).toBe('12,5');
    expect(formatNumber(30, 'fr')).toBe('30');
    expect(formatNumber(1234.56, 'en', 0)).toBe('1,235');
  });

  it('formate un mois et un jour en UTC (pas de décalage de fuseau)', () => {
    expect(formatMonth('2026-12', 'fr')).toMatch(/déc/);
    expect(formatMonth('2026-01', 'en')).toMatch(/Jan/);
    expect(formatDay('2026-12-05', 'fr')).toMatch(/5/);
    expect(formatDay('2026-12-05', 'fr')).toMatch(/déc/);
  });

  it('écrit la date locale AAAA-MM-JJ avec des zéros', () => {
    expect(toIsoDay(new Date(2026, 0, 5))).toBe('2026-01-05');
    expect(toIsoDay(new Date(2026, 11, 31))).toBe('2026-12-31');
  });
});
