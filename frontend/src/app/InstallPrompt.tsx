import { useEffect, useState } from 'react';
import { useTranslation } from 'react-i18next';

/** Événement non standard de Chrome / Edge / Android : l'appli est installable, on peut proposer l'installation. */
interface BeforeInstallPromptEvent extends Event {
  prompt: () => Promise<void>;
  userChoice: Promise<{ outcome: 'accepted' | 'dismissed' }>;
}

const DISMISSED_KEY = 'installDismissed';

function wasDismissed() {
  try {
    return localStorage.getItem(DISMISSED_KEY) === '1';
  } catch {
    return false;
  }
}

/**
 * Bandeau « Installer N3awen » (PWA, CDC section 3) : n'apparaît que si le navigateur dit que l'appli est installable
 * (HTTPS, manifeste et service worker en place) et que la personne ne l'a pas déjà refusé. Sur iPhone, Safari n'a pas
 * cet événement : l'installation passe par « Partager > Sur l'écran d'accueil ».
 */
export function InstallPrompt() {
  const { t } = useTranslation();
  const [event, setEvent] = useState<BeforeInstallPromptEvent | null>(null);

  useEffect(() => {
    if (wasDismissed()) return;
    const onPrompt = (e: Event) => {
      e.preventDefault();
      setEvent(e as BeforeInstallPromptEvent);
    };
    const onInstalled = () => setEvent(null);
    window.addEventListener('beforeinstallprompt', onPrompt);
    window.addEventListener('appinstalled', onInstalled);
    return () => {
      window.removeEventListener('beforeinstallprompt', onPrompt);
      window.removeEventListener('appinstalled', onInstalled);
    };
  }, []);

  if (!event) return null;

  function dismiss() {
    try {
      localStorage.setItem(DISMISSED_KEY, '1');
    } catch {
      /* stockage indisponible : le bandeau reviendra à la prochaine visite */
    }
    setEvent(null);
  }

  async function install() {
    if (!event) return;
    await event.prompt();
    await event.userChoice;
    // Accepté : « appinstalled » suit. Refusé : le navigateur ne redonne pas l'événement avant un moment.
    setEvent(null);
  }

  return (
    <div
      role="region"
      aria-label={t('install.title')}
      className="flex flex-wrap items-center gap-x-3 gap-y-2 bg-ink px-4 py-2 text-sm text-white"
    >
      <p className="min-w-0 flex-1 font-medium">{t('install.text')}</p>
      <button
        type="button"
        onClick={() => void install()}
        className="rounded-full bg-marigold px-4 py-1.5 font-semibold text-ink focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-white"
      >
        {t('install.action')}
      </button>
      <button
        type="button"
        onClick={dismiss}
        className="rounded-full px-3 py-1.5 text-white/90 underline focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-white"
      >
        {t('install.later')}
      </button>
    </div>
  );
}
