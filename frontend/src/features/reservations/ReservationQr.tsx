import { useEffect, useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { getReservationQr } from '../../shared/api/reservations';

/**
 * QR code de collecte de l'association (US-19). Le serveur le redessine à chaque appel à partir de la réservation :
 * il reste donc visible en rouvrant la page, contrairement au code à 6 chiffres.
 */
export function ReservationQr({ reservationId }: { reservationId: string }) {
  const { t } = useTranslation();
  const { data: blob, isError } = useQuery({
    queryKey: ['reservation-qr', reservationId],
    queryFn: () => getReservationQr(reservationId),
    retry: false,
    // Le jeton ne change pas tant que la réservation vit : inutile de le redemander.
    staleTime: Infinity,
    gcTime: 0,
  });
  const [url, setUrl] = useState<string | null>(null);

  useEffect(() => {
    if (!blob) return;
    const objectUrl = URL.createObjectURL(blob);
    setUrl(objectUrl);
    return () => URL.revokeObjectURL(objectUrl);
  }, [blob]);

  if (isError) {
    return (
      <p role="alert" className="text-sm text-gray-600">
        {t('reservation.qrError')}
      </p>
    );
  }
  if (!url) return null;
  return (
    <div className="space-y-2 rounded-2xl border border-gray-200 bg-white p-4 shadow-sm text-center">
      <p className="text-sm text-gray-600">{t('reservation.qrTitle')}</p>
      <img src={url} alt={t('reservation.qrAlt')} className="mx-auto h-56 w-56" />
      <p className="text-sm text-gray-600">{t('reservation.qrHelp')}</p>
    </div>
  );
}
