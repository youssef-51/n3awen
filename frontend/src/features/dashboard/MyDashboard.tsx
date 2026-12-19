import { useQuery } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { getMyStats } from '../../shared/api/stats';
import { useSession } from '../../shared/auth/session';
import { NoShowWarning } from '../../shared/ui/NoShowWarning';
import { KgChart } from './KgChart';
import { StatTile } from './StatTile';
import { formatMonth, formatNumber } from './format';

/** Tableau de bord du donateur et de l'association : impact, points, badges, kilos par mois (US-27). */
export default function MyDashboard() {
  const { t, i18n } = useTranslation();
  const role = useSession((s) => s.role);
  const locale = i18n.language;
  const isAssociation = role === 'ASSOCIATION';
  // ['my-stats'] est relue à chaque collecte (notification temps réel, code saisi) : les chiffres bougent en direct.
  const { data, isLoading, isError } = useQuery({ queryKey: ['my-stats'], queryFn: getMyStats });

  if (isLoading) return null;
  if (isError || !data) {
    return (
      <p role="alert" className="p-6 text-center text-red-600">
        {t('dashboard.loadError')}
      </p>
    );
  }
  const n = (value: number | undefined, decimals?: number) =>
    formatNumber(value ?? 0, locale, decimals);

  return (
    <section className="mx-auto max-w-3xl space-y-6 p-6">
      <h1 className="text-2xl font-bold">
        {t(isAssociation ? 'dashboard.titleAssociation' : 'dashboard.titleDonor')}
      </h1>

      <div className="grid grid-cols-2 gap-3">
        <StatTile index={0} label={t('dashboard.kg')} value={n(data.totalKg)} />
        <StatTile index={1} label={t('dashboard.meals')} value={n(data.mealsEstimate, 0)} />
        <StatTile index={2} label={t('dashboard.co2')} value={n(data.co2SavedKg)} />
        <StatTile
          index={3}
          label={t(isAssociation ? 'dashboard.collections' : 'dashboard.donations')}
          value={n(data.donationsCount, 0)}
        />
        <StatTile index={4} label={t('dashboard.points')} value={n(data.points, 0)} />
        {isAssociation && (
          <StatTile
            index={5}
            label={t('dashboard.noShows')}
            value={`${n(data.noShowCount, 0)}/${n(data.noShowLimit, 0)}`}
            hint={t('dashboard.noShowsHint')}
          />
        )}
      </div>

      {isAssociation && <NoShowWarning count={data.noShowCount} limit={data.noShowLimit} />}

      <div>
        <h2 className="text-lg font-semibold">{t('dashboard.badges')}</h2>
        {(data.badges ?? []).length === 0 ? (
          <p className="text-base text-gray-600">{t('dashboard.noBadges')}</p>
        ) : (
          <ul className="mt-2 flex flex-wrap gap-2">
            {(data.badges ?? []).map((code) => (
              <li
                key={code}
                className="rounded-full bg-green-50 px-3 py-1 text-base text-brand-dark"
              >
                {t(`dashboard.badge.${code}`, { defaultValue: code })}
              </li>
            ))}
          </ul>
        )}
      </div>

      <KgChart
        title={t('dashboard.monthlyKg')}
        unit={t('dashboard.unitKg')}
        columnLabel={t('dashboard.month')}
        locale={locale}
        points={(data.monthlyKg ?? []).map((m) => ({
          label: formatMonth(m.month ?? '', locale),
          kg: m.kg ?? 0,
        }))}
      />
    </section>
  );
}
