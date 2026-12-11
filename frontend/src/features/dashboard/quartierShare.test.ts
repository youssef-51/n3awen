import { OTHERS_COLOR, SLICE_COLORS, toSlices } from './quartierShare';

const row = (quartier: string | null, donations: number, kg = 0) => ({ quartier, donations, kg });

describe('toSlices', () => {
  it('ne donne aucune part sans don', () => {
    expect(toSlices(undefined)).toEqual([]);
    expect(toSlices([])).toEqual([]);
    expect(toSlices([row('Guéliz', 0, 5)])).toEqual([]); // des kilos mais aucun don publié : rien à partager
  });

  it('calcule la part de chaque quartier et les trie du plus actif au moins actif', () => {
    const slices = toSlices([row('Médina', 1), row('Guéliz', 3)]);

    expect(slices.map((s) => s.quartier)).toEqual(['Guéliz', 'Médina']);
    expect(slices.map((s) => s.share)).toEqual([0.75, 0.25]);
    expect(slices.map((s) => s.color)).toEqual([SLICE_COLORS[0], SLICE_COLORS[1]]);
  });

  it('garde « sans quartier » comme une part à part entière', () => {
    const slices = toSlices([row('Guéliz', 2), row(null, 6)]);

    expect(slices[0]).toMatchObject({ kind: 'none', quartier: null, donations: 6 });
    expect(slices[1]).toMatchObject({ kind: 'quartier', quartier: 'Guéliz' });
  });

  it('nomme tous les quartiers jusqu’à six, sans « Autres »', () => {
    const rows = ['A', 'B', 'C', 'D', 'E', 'F'].map((q, i) => row(q, 10 - i));

    const slices = toSlices(rows);

    expect(slices).toHaveLength(6);
    expect(slices.every((s) => s.kind === 'quartier')).toBe(true);
  });

  it('au-delà de six quartiers : les cinq plus actifs puis « Autres », six parts au plus', () => {
    const rows = ['A', 'B', 'C', 'D', 'E', 'F', 'G', 'H'].map((q, i) => row(q, 8 - i, 1));

    const slices = toSlices(rows);

    expect(slices).toHaveLength(6);
    expect(slices.slice(0, 5).map((s) => s.quartier)).toEqual(['A', 'B', 'C', 'D', 'E']);
    const others = slices[5];
    expect(others.kind).toBe('others');
    expect(others.donations).toBe(3 + 2 + 1); // F, G, H
    expect(others.kg).toBe(3);
    expect(others.color).toBe(OTHERS_COLOR); // gris neutre, jamais une teinte de série
    expect(slices.reduce((sum, s) => sum + s.share, 0)).toBeCloseTo(1);
  });

  it('départage deux quartiers à égalité de dons par les kilos collectés', () => {
    const slices = toSlices([row('A', 2, 1), row('B', 2, 9)]);

    expect(slices.map((s) => s.quartier)).toEqual(['B', 'A']);
  });
});
