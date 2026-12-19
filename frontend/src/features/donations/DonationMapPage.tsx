import { useState } from 'react';
import { CircleMarker, MapContainer, Popup, TileLayer, useMap } from 'react-leaflet';
import { isAxiosError } from 'axios';
import { useQuery } from '@tanstack/react-query';
import { Link } from 'react-router-dom';
import { getProfile } from '../../shared/api/profile';
import { useTranslation } from 'react-i18next';
import {
  searchDonations,
  type DonationDetail,
  type DonationType,
} from '../../shared/api/donations';
import { Button } from '../../shared/ui/Button';
import { useTimeLeft } from './useTimeLeft';
import { EmptyState } from '../../shared/ui/EmptyState';
import { StepReserve } from '../home/illustrations';

/** Centre de Marrakech tant que l'association n'a pas autorisé sa géolocalisation. */
const MARRAKECH: [number, number] = [31.6295, -7.9811];
const RADIUS_CHOICES = [1, 3, 5, 10];
const TYPES: DonationType[] = ['PLAT', 'PAIN', 'FRUIT', 'PACK', 'AUTRE'];
const URGENT_MS = 60 * 60 * 1000;

function Recenter({ center }: { center: [number, number] }) {
  const map = useMap();
  map.setView(center);
  return null;
}

/** « Carte des dons » (US-10) : carte Leaflet + liste, filtres distance / type / urgence. */
export default function DonationMapPage() {
  const { t, i18n } = useTranslation();
  const timeLeft = useTimeLeft();
  const [center, setCenter] = useState<[number, number]>(MARRAKECH);
  const [radiusKm, setRadiusKm] = useState(5);
  const [type, setType] = useState<DonationType | ''>('');
  const [urgent, setUrgent] = useState(false);

  // La position du navigateur ne sert qu'avec le consentement donné dans le profil (loi 09-08).
  const { data: profile } = useQuery({ queryKey: ['profile'], queryFn: getProfile });
  const canLocate = profile?.geolocationConsent === true;
  // Blocage après 3 non-collectes (N3W-28) : la carte reste consultable, seules les réservations sont refusées.
  const blockedUntil =
    profile?.blockedUntil && Date.parse(profile.blockedUntil) > Date.now()
      ? new Date(profile.blockedUntil).toLocaleString(i18n.language)
      : null;

  const { data, error } = useQuery({
    queryKey: ['donations', center, radiusKm, type, urgent],
    queryFn: () =>
      searchDonations({
        lat: center[0],
        lng: center[1],
        radiusKm,
        type: type || undefined,
        urgent: urgent || undefined,
      }),
    // Mise à jour en direct par WebSocket (/topic/donations, voir useRealtimeNotifications) ;
    // ce rafraîchissement lent ne sert que de filet de sécurité si la connexion temps réel est coupée.
    refetchInterval: 60_000,
    retry: false,
  });

  function locate() {
    navigator.geolocation?.getCurrentPosition((pos) =>
      setCenter([pos.coords.latitude, pos.coords.longitude]),
    );
  }

  if (isAxiosError(error) && error.response?.status === 403) {
    return (
      <section className="mx-auto max-w-md space-y-4 p-6 text-center">
        <p role="alert" className="text-base">
          {t('map.notVerified')}
        </p>
        <Link to="/association/verification" className="block text-brand underline">
          {t('map.goVerification')}
        </Link>
      </section>
    );
  }

  const donations = data?.content ?? [];

  return (
    <section className="mx-auto max-w-3xl space-y-3 p-4">
      <h1 className="text-2xl font-bold">{t('map.title')}</h1>
      {blockedUntil && (
        <p
          role="status"
          className="rounded-lg border border-red-300 bg-red-50 p-3 text-base text-red-700"
        >
          {t('map.blockedBanner', { date: blockedUntil })}
        </p>
      )}

      <div className="grid grid-cols-2 gap-2">
        <label className="block text-base">
          {t('map.distance')}
          <select
            value={radiusKm}
            onChange={(e) => setRadiusKm(Number(e.target.value))}
            className="mt-1 min-h-12 w-full rounded-lg border border-gray-300 px-2 text-base"
          >
            {RADIUS_CHOICES.map((km) => (
              <option key={km} value={km}>
                {km} km
              </option>
            ))}
          </select>
        </label>
        <label className="block text-base">
          {t('map.type')}
          <select
            value={type}
            onChange={(e) => setType(e.target.value as DonationType | '')}
            className="mt-1 min-h-12 w-full rounded-lg border border-gray-300 px-2 text-base"
          >
            <option value="">{t('map.allTypes')}</option>
            {TYPES.map((tp) => (
              <option key={tp} value={tp}>
                {t(`map.types.${tp}`)}
              </option>
            ))}
          </select>
        </label>
      </div>
      <label className="flex items-center gap-3 text-base">
        <input
          type="checkbox"
          checked={urgent}
          onChange={(e) => setUrgent(e.target.checked)}
          className="size-6"
        />
        {t('map.urgentOnly')}
      </label>
      <div>
        {canLocate ? (
          <>
            <Button variant="outline" onClick={locate}>
              {t('map.locate')}
            </Button>
            <p className="mt-1 text-sm text-gray-600">{t('map.locateHelp')}</p>
          </>
        ) : (
          <p className="text-sm text-gray-600">
            {t('map.locateConsentNeeded')}{' '}
            <Link to="/profile" className="text-brand underline">
              {t('map.goProfile')}
            </Link>
          </p>
        )}
      </div>

      <MapContainer center={center} zoom={13} className="h-72 w-full rounded-lg">
        <Recenter center={center} />
        <TileLayer
          attribution="&copy; OpenStreetMap"
          url="https://tile.openstreetmap.org/{z}/{x}/{y}.png"
        />
        {donations.map((d) => (
          <DonationMarker key={d.id} donation={d} timeLeft={timeLeft} />
        ))}
      </MapContainer>

      <ul className="space-y-2" aria-label={t('map.title')}>
        {donations.length === 0 && (
          <li>
            <EmptyState Art={StepReserve} message={t('map.empty')} />
          </li>
        )}
        {donations.map((d) => (
          <DonationRow key={d.id} donation={d} timeLeft={timeLeft} />
        ))}
      </ul>
    </section>
  );
}

function isUrgent(d: DonationDetail) {
  return new Date(d.expireAt!).getTime() - Date.now() < URGENT_MS;
}

function DonationMarker({
  donation: d,
  timeLeft,
}: {
  donation: DonationDetail;
  timeLeft: (e: string) => string;
}) {
  const { t } = useTranslation();
  return (
    <CircleMarker
      center={[d.latitude!, d.longitude!]}
      radius={10}
      pathOptions={{ color: isUrgent(d) ? '#F59E0B' : '#0E7C5B', fillOpacity: 0.8 }}
    >
      <Popup>
        <strong>{d.title}</strong>
        <br />
        {timeLeft(d.expireAt!)}
        <br />
        <Link to={`/donations/${d.id}`}>{t('map.seeDetail')}</Link>
      </Popup>
    </CircleMarker>
  );
}

function DonationRow({
  donation: d,
  timeLeft,
}: {
  donation: DonationDetail;
  timeLeft: (e: string) => string;
}) {
  const { t } = useTranslation();
  return (
    <li className="flex items-center justify-between gap-3 rounded-2xl border border-gray-200 bg-white p-4 shadow-sm">
      <div>
        <Link to={`/donations/${d.id}`} className="text-base font-semibold text-brand underline">
          {d.title}
        </Link>
        <p className="text-sm text-gray-600">
          {t(`map.types.${d.type}`)} · {d.quantity} · {t('map.away', { km: d.distanceKm })}
        </p>
        <p className="text-sm text-gray-600">{d.donorName}</p>
      </div>
      <div className="text-end">
        {isUrgent(d) && (
          <span className="rounded bg-urgent px-2 py-1 text-sm font-semibold text-black">
            {t('map.urgent')}
          </span>
        )}
        <p className="mt-1 text-sm">{t('map.left', { time: timeLeft(d.expireAt!) })}</p>
      </div>
    </li>
  );
}
