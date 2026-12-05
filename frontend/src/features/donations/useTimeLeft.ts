import { useTranslation } from 'react-i18next';

/** Libellé du temps restant avant l'heure limite (expireAt vient du serveur). */
export function useTimeLeft() {
  const { t } = useTranslation();
  return (expireAt: string) => {
    const ms = new Date(expireAt).getTime() - Date.now();
    if (ms <= 0) return t('map.expired');
    const minutes = Math.floor(ms / 60000);
    return minutes < 60
      ? t('map.minutes', { count: minutes })
      : t('map.hours', { h: Math.floor(minutes / 60), m: minutes % 60 });
  };
}
