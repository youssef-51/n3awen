import { Cell, Pie, PieChart, ResponsiveContainer, Tooltip } from 'recharts';
import { useTranslation } from 'react-i18next';
import type { AdminStats } from '../../shared/api/stats';
import { quartierName } from '../../shared/i18n/quartier';
import { formatNumber } from './format';
import { toSlices, type Slice } from './quartierShare';

/**
 * Activité par quartier du donateur (N3W-69) : diagramme circulaire des dons publiés sur la période, avec sa légende
 * (nom, dons, part, kilos collectés). Les couleurs ne portent pas l'identité seule : la légende nomme chaque part.
 * Un graphique n'est pas lisible par un lecteur d'écran : le détail de tous les quartiers est donné dans un
 * tableau masqué visuellement (sr-only).
 */
export function QuartierDonut({
  rows,
  locale,
}: {
  rows: AdminStats['perQuartier'];
  locale: string;
}) {
  const { t } = useTranslation();
  const slices = toSlices(rows);
  const total = slices.reduce((sum, s) => sum + s.donations, 0);
  const n = (value: number, decimals?: number) => formatNumber(value, locale, decimals);

  const label = (s: Slice) =>
    s.kind === 'none'
      ? t('dashboard.quartierNone')
      : s.kind === 'others'
        ? t('dashboard.quartierOthers')
        : quartierName(t, s.quartier ?? '');
  const rowLabel = (quartier: string | null | undefined) =>
    quartier ? quartierName(t, quartier) : t('dashboard.quartierNone');

  return (
    <figure className="space-y-2">
      <figcaption className="text-lg font-semibold">{t('dashboard.quartierTitle')}</figcaption>
      <p className="text-sm text-gray-600">{t('dashboard.quartierHint')}</p>

      {slices.length === 0 ? (
        <p className="text-base text-gray-600">{t('dashboard.quartierEmpty')}</p>
      ) : (
        <div className="flex flex-wrap items-center gap-6">
          <div aria-hidden="true" className="relative h-48 w-48 shrink-0">
            <ResponsiveContainer width="100%" height="100%">
              <PieChart>
                <Pie
                  data={slices.map((s) => ({ name: label(s), donations: s.donations }))}
                  dataKey="donations"
                  nameKey="name"
                  innerRadius="58%"
                  outerRadius="100%"
                  startAngle={90}
                  endAngle={-270}
                  stroke="#ffffff"
                  strokeWidth={2}
                  isAnimationActive={false}
                >
                  {slices.map((s) => (
                    <Cell key={`${s.kind}-${s.quartier}`} fill={s.color} />
                  ))}
                </Pie>
                <Tooltip
                  formatter={(value) => [
                    `${n(Number(value), 0)} ${t('dashboard.quartierDonationsUnit')}`,
                    t('dashboard.quartierDonations'),
                  ]}
                />
              </PieChart>
            </ResponsiveContainer>
            <div className="pointer-events-none absolute inset-0 flex flex-col items-center justify-center">
              <span className="text-2xl font-bold">{n(total, 0)}</span>
              <span className="text-sm text-gray-600">{t('dashboard.quartierDonationsUnit')}</span>
            </div>
          </div>

          <table className="min-w-60 flex-1 text-base" aria-label={t('dashboard.quartierTitle')}>
            <thead>
              <tr className="text-start text-sm text-gray-600">
                <th scope="col" className="py-1 text-start font-medium">
                  {t('dashboard.quartierColumn')}
                </th>
                <th scope="col" className="px-2 py-1 text-end font-medium">
                  {t('dashboard.quartierDonations')}
                </th>
                <th scope="col" className="px-2 py-1 text-end font-medium">
                  {t('dashboard.quartierShare')}
                </th>
                <th scope="col" className="py-1 text-end font-medium">
                  {t('dashboard.unitKg')}
                </th>
              </tr>
            </thead>
            <tbody>
              {slices.map((s) => (
                <tr key={`${s.kind}-${s.quartier}`} className="border-t">
                  <th scope="row" className="py-2 text-start font-normal">
                    <span
                      aria-hidden="true"
                      className="me-2 inline-block h-3 w-3 rounded-sm align-middle"
                      style={{ backgroundColor: s.color }}
                    />
                    {label(s)}
                  </th>
                  <td className="px-2 py-2 text-end">{n(s.donations, 0)}</td>
                  <td className="px-2 py-2 text-end">{n(s.share * 100, 0)} %</td>
                  <td className="py-2 text-end">{n(s.kg)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}

      {/* sr-only sur un div, pas sur la table : une table sort de ses 1 px et fait déborder la page sur mobile */}
      {(rows ?? []).length > 0 && (
        <div className="sr-only">
          <table>
            <caption>{t('dashboard.quartierDetail')}</caption>
            <thead>
              <tr>
                <th scope="col">{t('dashboard.quartierColumn')}</th>
                <th scope="col">{t('dashboard.quartierDonations')}</th>
                <th scope="col">{t('dashboard.unitKg')}</th>
              </tr>
            </thead>
            <tbody>
              {(rows ?? []).map((r) => (
                <tr key={r.quartier ?? 'none'}>
                  <th scope="row">{rowLabel(r.quartier)}</th>
                  <td>{n(r.donations ?? 0, 0)}</td>
                  <td>{n(r.kg ?? 0)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </figure>
  );
}
