const MUTED_KEY = 'n3awen.notifications.muted';

export function isSoundMuted() {
  try {
    return window.localStorage.getItem(MUTED_KEY) === '1';
  } catch {
    return false;
  }
}

export function setSoundMuted(muted: boolean) {
  try {
    window.localStorage.setItem(MUTED_KEY, muted ? '1' : '0');
  } catch {
    // stockage indisponible (navigation privée) : le choix vaut jusqu'au rechargement
  }
}

/**
 * Son discret à l'arrivée d'une notification : deux notes brèves et douces, synthétisées (aucun fichier à charger).
 * Le navigateur refuse de jouer un son avant le premier geste de l'utilisateur : dans ce cas on se tait.
 */
export function playNotificationSound() {
  if (isSoundMuted()) return;
  try {
    const Context =
      window.AudioContext ??
      (window as unknown as { webkitAudioContext?: typeof AudioContext }).webkitAudioContext;
    if (!Context) return;
    const context = new Context();
    const start = context.currentTime;
    [660, 880].forEach((frequency, i) => {
      const oscillator = context.createOscillator();
      const gain = context.createGain();
      oscillator.frequency.value = frequency;
      gain.gain.setValueAtTime(0.0001, start + i * 0.12);
      gain.gain.exponentialRampToValueAtTime(0.08, start + i * 0.12 + 0.02);
      gain.gain.exponentialRampToValueAtTime(0.0001, start + i * 0.12 + 0.18);
      oscillator.connect(gain).connect(context.destination);
      oscillator.start(start + i * 0.12);
      oscillator.stop(start + i * 0.12 + 0.2);
    });
    window.setTimeout(() => void context.close(), 600);
  } catch {
    // pas de son possible : la notification s'affiche quand même
  }
}
