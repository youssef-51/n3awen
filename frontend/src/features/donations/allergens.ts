/** Les 14 allergènes à déclaration obligatoire proposés au donateur (mêmes codes que le serveur). */
export const ALLERGENS = [
  'GLUTEN',
  'CRUSTACES',
  'OEUFS',
  'POISSON',
  'ARACHIDES',
  'SOJA',
  'LAIT',
  'FRUITS_A_COQUE',
  'CELERI',
  'MOUTARDE',
  'SESAME',
  'SULFITES',
  'LUPIN',
  'MOLLUSQUES',
] as const;

export const STORAGES = ['CHAUD', 'FROID', 'AMBIANT'] as const;
export type Storage = (typeof STORAGES)[number];
