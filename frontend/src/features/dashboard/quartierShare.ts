import type { AdminStats } from '../../shared/api/stats';

export type QuartierRow = NonNullable<AdminStats['perQuartier']>[number];

export interface Slice {
  /** « none » (sans quartier), « others » (regroupement) ou le nom officiel du quartier. */
  kind: 'quartier' | 'none' | 'others';
  quartier: string | null;
  donations: number;
  kg: number;
  /** Part des dons de la période, entre 0 et 1. */
  share: number;
  color: string;
}

/**
 * Couleurs des parts, dans l'ordre : les six premières teintes catégorielles de la palette validée (écart de
 * couleur entre voisines contrôlé pour les daltoniens), puis un gris neutre pour « Autres », jamais une teinte de série.
 * Les couleurs ne portent pas l'identité seule : chaque part est nommée dans la légende.
 */
export const SLICE_COLORS = ['#257de0', '#f47230', '#00b894', '#f2a600', '#ee7fac', '#008a17'];
export const OTHERS_COLOR = '#8a8f98';
/** Un diagramme circulaire n'est lisible qu'avec peu de parts : six au plus, « Autres quartiers » compris. */
export const MAX_SLICES = 6;

/**
 * Parts du diagramme : les quartiers les plus actifs (par dons publiés), au plus six parts, le reste regroupé en
 * « Autres quartiers » (un diagramme circulaire n'est lisible qu'avec peu de parts). Les quartiers sans don sont écartés ;
 * « sans quartier » est une part comme une autre. Vide s'il n'y a aucun don.
 */
export function toSlices(rows: QuartierRow[] | undefined): Slice[] {
  const withDonations = (rows ?? [])
    .map((r) => ({ quartier: r.quartier ?? null, donations: r.donations ?? 0, kg: r.kg ?? 0 }))
    .filter((r) => r.donations > 0)
    .sort((a, b) => b.donations - a.donations || b.kg - a.kg);
  const total = withDonations.reduce((sum, r) => sum + r.donations, 0);
  if (total === 0) return [];

  // Jusqu'à 6 quartiers : tous nommés. Au-delà : les 5 plus actifs, et « Autres quartiers » pour le reste (6 parts)
  const named = withDonations.length > MAX_SLICES ? MAX_SLICES - 1 : withDonations.length;
  const slices: Slice[] = withDonations.slice(0, named).map((r, i) => ({
    kind: r.quartier === null ? 'none' : 'quartier',
    quartier: r.quartier,
    donations: r.donations,
    kg: r.kg,
    share: r.donations / total,
    color: SLICE_COLORS[i],
  }));
  const rest = withDonations.slice(named);
  if (rest.length > 0) {
    const donations = rest.reduce((sum, r) => sum + r.donations, 0);
    slices.push({
      kind: 'others',
      quartier: null,
      donations,
      kg: rest.reduce((sum, r) => sum + r.kg, 0),
      share: donations / total,
      color: OTHERS_COLOR,
    });
  }
  return slices;
}
