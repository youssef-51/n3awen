import { useEffect, useId, useRef } from 'react';
import { useTranslation } from 'react-i18next';

/**
 * Caméra qui lit le QR code de l'association (US-19). html5-qrcode est chargé à l'ouverture seulement : la bibliothèque
 * pèse lourd et ne sert qu'à ce moment-là. La caméra exige HTTPS (ou localhost) ; sans elle, onUnavailable laisse
 * le donateur saisir le code à 6 chiffres.
 */
export function QrScanner({
  onScan,
  onUnavailable,
}: {
  onScan: (text: string) => void;
  onUnavailable: () => void;
}) {
  const { t } = useTranslation();
  const elementId = `qr-reader-${useId().replace(/\W/g, '')}`;
  // Les callbacks changent à chaque rendu du parent : la caméra ne doit pas redémarrer pour autant.
  const callbacks = useRef({ onScan, onUnavailable });
  callbacks.current = { onScan, onUnavailable };

  useEffect(() => {
    let cancelled = false;
    let scanner: import('html5-qrcode').Html5Qrcode | null = null;
    let delivered = false;

    const start = async () => {
      const { Html5Qrcode } = await import('html5-qrcode');
      if (cancelled) return;
      scanner = new Html5Qrcode(elementId, false);
      await scanner.start(
        { facingMode: 'environment' },
        { fps: 10, qrbox: { width: 240, height: 240 } },
        (text) => {
          // La caméra relit le même QR plusieurs fois par seconde : un seul envoi.
          if (delivered) return;
          delivered = true;
          callbacks.current.onScan(text);
        },
        () => undefined,
      );
    };
    start().catch(() => {
      if (!cancelled) callbacks.current.onUnavailable();
    });

    return () => {
      cancelled = true;
      const running = scanner;
      if (running) {
        // stop() échoue si la caméra n'a jamais démarré : rien à éteindre dans ce cas.
        running
          .stop()
          .then(() => running.clear())
          .catch(() => undefined);
      }
    };
  }, [elementId]);

  return (
    <div
      id={elementId}
      role="region"
      aria-label={t('myDonations.scanStarting')}
      className="mx-auto w-full max-w-xs overflow-hidden rounded-lg bg-black"
    />
  );
}
