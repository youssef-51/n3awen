import { describe, expect, it } from 'vitest';
import fr from './fr.json';
import ar from './ar.json';
import { setLanguage } from './i18n';

type Tree = { [key: string]: string | Tree };

function flatten(tree: Tree, prefix = ''): Record<string, string> {
  return Object.entries(tree).reduce<Record<string, string>>((acc, [key, value]) => {
    if (typeof value === 'string') acc[prefix + key] = value;
    else Object.assign(acc, flatten(value, `${prefix}${key}.`));
    return acc;
  }, {});
}

const frKeys = flatten(fr as Tree);
const arKeys = flatten(ar as Tree);
/** Clés de pluriel : « x_one » / « x_other » en français, six formes en arabe. */
const PLURAL_SUFFIX = /_(zero|one|two|few|many|other)$/;
const base = (key: string) => key.replace(PLURAL_SUFFIX, '');

describe('traductions fr / ar', () => {
  it("l'arabe couvre tous les libellés du français", () => {
    const frBases = new Set(Object.keys(frKeys).map(base));
    const arBases = new Set(Object.keys(arKeys).map(base));
    expect([...frBases].filter((k) => !arBases.has(k))).toEqual([]);
  });

  it('les libellés arabes ne sont pas du français recopié (hors noms propres et unités)', () => {
    const copied = Object.keys(frKeys).filter(
      (k) => k in arKeys && frKeys[k] === arKeys[k] && /[a-zà-ÿ]{4,}/i.test(frKeys[k]!),
    );
    expect(copied).toEqual(['app.title']);
  });

  it('les variables {{...}} des phrases sont les mêmes dans les deux langues (hors formes de pluriel)', () => {
    // « une seule » / « deux » en arabe s'écrivent sans le nombre : seules les phrases simples sont comparées.
    const vars = (text: string) =>
      [...text.matchAll(/\{\{\s*(\w+)\s*\}\}/g)].map((m) => m[1]).sort();
    const different = Object.keys(frKeys).filter(
      (k) =>
        k in arKeys &&
        !PLURAL_SUFFIX.test(k) &&
        vars(frKeys[k]!).join() !== vars(arKeys[k]!).join(),
    );
    expect(different).toEqual([]);
  });
});

describe("sens d'écriture", () => {
  it("l'arabe passe la page en droite à gauche, le français la remet à gauche à droite", () => {
    setLanguage('ar');
    expect(document.documentElement.dir).toBe('rtl');
    expect(document.documentElement.lang).toBe('ar');
    setLanguage('fr');
    expect(document.documentElement.dir).toBe('ltr');
    expect(document.documentElement.lang).toBe('fr');
  });
});
