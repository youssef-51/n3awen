/**
 * Horloge du serveur (US-16). Le serveur envoie son heure dans l'en-tête X-Server-Time ; on en déduit l'écart
 * avec l'horloge du téléphone. Tous les compte à rebours (expiresAt, lockedUntil…) se calculent avec serverNow(),
 * jamais avec Date.now() : un téléphone en avance ou en retard affiche quand même le bon temps restant.
 */
let offsetMs = 0;

/** Heure du serveur, en millisecondes depuis 1970. */
export function serverNow() {
  return Date.now() + offsetMs;
}

/**
 * Met à jour l'écart. sentAt et receivedAt encadrent la requête : le serveur a répondu à peu près au milieu,
 * on compare donc son heure au milieu de l'aller-retour pour ne pas compter la latence.
 */
export function syncServerClock(header: unknown, sentAt: number, receivedAt: number) {
  if (typeof header !== 'string' || !/^\d+$/.test(header)) return;
  const serverMs = Number(header);
  offsetMs = serverMs - (sentAt + receivedAt) / 2;
}

/** Pour les tests. */
export function resetServerClock() {
  offsetMs = 0;
}
