import { useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import { Link } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import { getAdminStats } from '../../shared/api/stats';
import { KgChart } from './KgChart';
import { QuartierDonut } from './QuartierDonut';
import { StatTile } from './StatTile';
import { formatDay, formatNumber, toIsoDay } from './format';

/** Objectif du CDC : plus de 70 % des dons réservés sont collectés. */
const COLLECTION_TARGET = 0.7;

function defaultRange() {
  const to = new Date();
  const from = new Date();
  from.setDate(from.getDate() - 29);
  return { from: toIsoDay(from), to: toIsoDay(to) };
}

/** Statistiques de la plateforme pour l'admin : impact, courbe par jour, top donateurs, taux de collecte (US-27). */
export default function AdminDashboard() {
  const { t, i18n } = useTranslation();
  const locale = i18n.language;
  const [range, setRange] = useState(defaultRange);
  const rangeValid = Boolean(range.from) && Boolean(range.to) && range.from <= range.to;
  const { data, isLoading, isError } = useQuery({
    queryKey: ['admin-stats', range.from, range.to],
    queryFn: () => getAdminStats(range),
    enabled: rangeValid,
  });

  const n = (value: number | undefined, decimals?: number) =>
    formatNumber(value ?? 0, locale, decimals);

  return (
    <section className="mx-auto max-w-3xl space-y-6 p-6">
      <h1 className="text-2xl font-bold">{t('dashboard.titleAdmin')}</h1>

      <div className="flex flex-wrap items-end gap-3">
        <label className="space-y-1 text-base font-medium">
          <span className="block">{t('dashboard.from')}</span>
          <input
            type="date"
            value={range.from}
            max={range.to}
            onChange={(e) => setRange({ ...range, from: e.target.value })}
            className="min-h-12 rounded-lg border border-gray-300 px-3 text-base"
          />
        </label>
        <label className="space-y-1 text-base font-medium">
          <span className="block">{t('dashboard.to')}</span>
          <input
            type="date"
            value={range.to}
            min={range.from}
            onChange={(e) => setRange({ ...range, to: e.target.value })}
            className="min-h-12 rounded-lg border border-gray-300 px-3 text-base"
          />
        </label>
      </div>
      {!rangeValid && (
        <p role="alert" className="text-base text-red-600">
          {t('dashboard.rangeInvalid')}
        </p>
      )}
      {isError && (
        <p role="alert" className="text-base text-red-600">
          {t('dashboard.loadError')}
        </p>
      )}
      {isLoading && rangeValid && (
        <p className="text-base text-gray-600">{t('dashboard.loading')}</p>
      )}

      {data && (
        <>
          <div className="grid grid-cols-2 gap-3">
            <StatTile label={t('dashboard.kg')} value={n(data.totalKg)} />
            <StatTile label={t('dashboard.meals')} value={n(data.mealsEstimate, 0)} />
            <StatTile label={t('dashboard.co2')} value={n(data.co2SavedKg)} />
            <StatTile label={t('dashboard.collected')} value={n(data.collectedCount, 0)} />
            <StatTile label={t('dashboard.donationsPosted')} value={n(data.donationsCount, 0)} />
            <StatTile label={t('dashboard.activeUsers')} value={n(data.activeUsers, 0)} />
            <StatTile
              label={t('dashboard.collectionRate')}
              value={data.collectionRate == null ? '—' : `${n(data.collectionRate * 100, 0)} %`}
              hint={
                data.collectionRate == null
                  ? t('dashboard.noFinishedReservations')
                  : data.collectionRate > COLLECTION_TARGET
                    ? t('dashboard.targetReached')
                    : t('dashboard.targetMissed')
              }
            />
            <StatTile
              label={t('dashboard.avgCollect')}
              value={
                data.averageReservationToCollectMinutes == null
                  ? '—'
                  : t('dashboard.minutes', {
                      count: Math.round(data.averageReservationToCollectMinutes),
                    })
              }
            />
          </div>

          <div className="grid grid-cols-2 gap-3">
            <Link
              to="/admin/associations"
              className="rounded-xl border border-brand p-4 text-brand"
            >
              <span className="block text-3xl font-bold">{n(data.pendingAssociations, 0)}</span>
              <span className="text-base">{t('dashboard.pendingAssociations')}</span>
            </Link>
            <div className="rounded-xl border border-gray-200 p-4">
              <span className="block text-3xl font-bold text-brand-dark">
                {n(data.openReports, 0)}
              </span>
              <span className="text-base text-gray-700">{t('dashboard.openReports')}</span>
            </div>
          </div>

          <KgChart
            title={t('dashboard.kgPerDay')}
            unit={t('dashboard.unitKg')}
            columnLabel={t('dashboard.day')}
            locale={locale}
            points={(data.perDay ?? []).map((d) => ({
              label: formatDay(d.date ?? '', locale),
              kg: d.kg ?? 0,
            }))}
          />

          <QuartierDonut rows={data.perQuartier} locale={locale} />

          <div>
            <h2 className="text-lg font-semibold">{t('dashboard.topDonors')}</h2>
            {(data.topDonors ?? []).length === 0 ? (
              <p className="text-base text-gray-600">{t('dashboard.noDonors')}</p>
            ) : (
              <ol className="mt-2 space-y-1">
                {(data.topDonors ?? []).map((donor, i) => (
                  <li
                    key={`${donor.name}-${i}`}
                    className="flex justify-between border-b py-2 text-base"
                  >
                    <span>
                      {i + 1}. {donor.name}
                    </span>
                    <span className="font-semibold">
                      {n(donor.kg)} {t('dashboard.unitKg')}
                    </span>
                  </li>
                ))}
              </ol>
            )}
          </div>
        </>
      )}
    </section>
  );
}
