import i18n from 'i18next';
import '../i18n/i18n';
import { formatDistance } from './formatDistance';

describe('formatDistance', () => {
  const fr = i18n.getFixedT('fr');
  const ar = i18n.getFixedT('ar');

  it('arrondit à 10 m sous un kilomètre', () => {
    expect(formatDistance(800, 'fr', fr)).toBe('800 m');
    expect(formatDistance(834, 'fr', fr)).toBe('830 m');
    expect(formatDistance(3, 'fr', fr)).toBe('10 m');
  });

  it('passe en kilomètres avec une virgule décimale française', () => {
    expect(formatDistance(1234, 'fr', fr).replace(/\s/g, ' ')).toBe('1,2 km');
    expect(formatDistance(4915, 'fr', fr)).toBe('4,9 km');
    expect(formatDistance(5000, 'fr', fr)).toBe('5 km');
    expect(formatDistance(997, 'fr', fr)).toBe('1 km');
  });

  it('utilise les unités arabes dans l’interface arabe', () => {
    expect(formatDistance(800, 'ar', ar)).toContain('م');
    expect(formatDistance(3300, 'ar', ar)).toContain('كم');
  });
});
