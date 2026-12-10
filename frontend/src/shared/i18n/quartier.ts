import type { TFunction } from 'i18next';

/**
 * Nom d'un quartier dans la langue de l'écran. Le serveur et la base gardent le nom officiel français (c'est lui qui
 * est envoyé et comparé) ; seul l'affichage est traduit. Un quartier absent des traductions (ancienne saisie libre)
 * s'affiche tel quel.
 */
export function quartierName(t: TFunction, name: string) {
  return t(`quartiers.${name}`, { defaultValue: name });
}
