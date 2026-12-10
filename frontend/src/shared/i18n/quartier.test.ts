import fr from './fr.json';
import ar from './ar.json';
import i18n from './i18n';
import { quartierName } from './quartier';

/** Les 19 quartiers du serveur (Quartiers.java). Si on en ajoute un là-bas, il faut le traduire ici. */
const SERVER_QUARTIERS = [
  'Guéliz',
  'Médina',
  'Daoudiate',
  'Massira',
  'Sidi Youssef Ben Ali',
  'Agdal',
  'Amerchich',
  'Annakhil',
  'Azzouzia',
  'Bab Doukkala',
  'Hivernage',
  'Issil',
  'Kasbah',
  'Mellah',
  'Mhamid',
  'Palmeraie',
  'Semlalia',
  'Sidi Ghanem',
  'Targa',
];

describe('quartierName', () => {
  afterEach(async () => {
    await i18n.changeLanguage('fr');
  });

  it('traduit chaque quartier du serveur en français et en arabe', () => {
    expect(Object.keys(fr.quartiers).sort()).toEqual([...SERVER_QUARTIERS].sort());
    expect(Object.keys(ar.quartiers).sort()).toEqual([...SERVER_QUARTIERS].sort());
    for (const q of SERVER_QUARTIERS) {
      expect((ar.quartiers as Record<string, string>)[q]).toMatch(/[؀-ۿ]/);
    }
  });

  it('affiche le nom arabe quand la langue est l’arabe, le nom français sinon', async () => {
    expect(quartierName(i18n.t, 'Guéliz')).toBe('Guéliz');
    await i18n.changeLanguage('ar');
    expect(quartierName(i18n.t, 'Guéliz')).toBe('جيليز');
    expect(quartierName(i18n.t, 'Sidi Youssef Ben Ali')).toBe('سيدي يوسف بن علي');
  });

  it('laisse tel quel un ancien quartier saisi librement', async () => {
    await i18n.changeLanguage('ar');
    expect(quartierName(i18n.t, 'Hay Mohammadi')).toBe('Hay Mohammadi');
  });
});
