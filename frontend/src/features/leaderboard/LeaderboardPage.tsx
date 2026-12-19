import { useState } from 'react';
import { keepPreviousData, useQuery } from '@tanstack/react-query';
import { Navigate } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import { getLeaderboard, type LeaderboardEntry } from '../../shared/api/leaderboard';
import { useSession } from '../../shared/auth/session';
import { quartierName } from '../../shared/i18n/quartier';
import { formatNumber } from '../dashboard/format';

const GLOBAL = 'global';

/** Mois en cours au format AAAA-MM, en UTC comme sur le serveur. */
function currentMonth() {
  const now = new Date();
  return `${now.getUTCFullYear()}-${String(now.getUTCMonth() + 1).padStart(2, '0')}`;
}

/** « 2026-12 » décalé de {@code delta} mois. */
function shiftMonth(month: string, delta: number) {
  const [year, m] = month.split('-').map(Number);
  const d = new Date(Date.UTC(year, m - 1 + delta, 1));
  return `${d.getUTCFullYear()}-${String(d.getUTCMonth() + 1).padStart(2, '0')}`;
}

/** « 2026-12 » -> « décembre 2026 » (ou l'équivalent arabe). */
function monthTitle(month: string, locale: string) {
  const [year, m] = month.split('-').map(Number);
  return new Intl.DateTimeFormat(locale, {
    month: 'long',
    year: 'numeric',
    timeZone: 'UTC',
  }).format(new Date(Date.UTC(year, m - 1, 1)));
}

/** Classement du mois, global ou par quartier (US-26). Remis à zéro le 1er : chaque mois a son classement. */
export default function LeaderboardPage() {
  const { t, i18n } = useTranslation();
  const role = useSession((s) => s.role);
  const locale = i18n.language === 'ar' ? 'ar-MA' : 'fr-FR';
  const thisMonth = currentMonth();
  const [scope, setScope] = useState(GLOBAL);
  const [month, setMonth] = useState(thisMonth);

  const { data, isLoading, isError } = useQuery({
    queryKey: ['leaderboard', scope, month],
    queryFn: () => getLeaderboard({ scope, month }),
    enabled: role !== null,
    placeholderData: keepPreviousData, // le tableau reste affiché pendant le changement de mois ou de quartier
  });

  if (!role) return <Navigate to="/login" replace />;
  if (isLoading) return null;
  if (isError || !data) {
    return (
      <p role="alert" className="p-6 text-center text-red-600">
        {t('leaderboard.loadError')}
      </p>
    );
  }

  const entries = data.entries;
  const outsideTop = data.me && !entries.some((e) => e.me) ? data.me : null;

  return (
    <section className="mx-auto max-w-3xl space-y-5 p-6">
      <h1 className="text-2xl font-bold">{t('leaderboard.title')}</h1>

      <div className="flex flex-wrap items-center justify-between gap-3">
        <div className="flex items-center gap-2">
          <button
            type="button"
            onClick={() => setMonth(shiftMonth(month, -1))}
            aria-label={t('leaderboard.previousMonth')}
            className="rounded-full border-2 border-ink bg-white px-4 py-1 text-ink"
          >
            ‹
          </button>
          <span className="min-w-36 text-center font-medium" aria-live="polite">
            {monthTitle(month, locale)}
          </span>
          <button
            type="button"
            onClick={() => setMonth(shiftMonth(month, 1))}
            disabled={month >= thisMonth}
            aria-label={t('leaderboard.nextMonth')}
            className="rounded-full border-2 border-ink bg-white px-4 py-1 text-ink disabled:opacity-40"
          >
            ›
          </button>
        </div>

        <label className="flex items-center gap-2 text-sm">
          {t('leaderboard.scope')}
          <select
            value={scope}
            onChange={(e) => setScope(e.target.value)}
            className="rounded-xl border border-gray-300 bg-white px-3 py-1.5"
          >
            <option value={GLOBAL}>{t('leaderboard.global')}</option>
            {data.quartiers.map((q) => (
              <option key={q} value={q}>
                {quartierName(t, q)}
              </option>
            ))}
          </select>
        </label>
      </div>

      <p className="text-sm text-gray-600">{t('leaderboard.hint')}</p>

      {entries.length === 0 ? (
        <p className="py-6 text-center text-gray-600">{t('leaderboard.empty')}</p>
      ) : (
        <ol className="divide-y divide-gray-200 overflow-hidden rounded-2xl border border-gray-200 bg-white shadow-sm">
          {entries.map((e) => (
            <Row key={`${e.rank}-${e.name}`} entry={e} locale={locale} />
          ))}
        </ol>
      )}

      {outsideTop && (
        <div>
          <h2 className="mb-1 text-sm font-semibold text-gray-600">
            {t('leaderboard.myPosition')}
          </h2>
          <ol className="overflow-hidden rounded-2xl border border-gray-200 bg-white shadow-sm">
            <Row entry={outsideTop} locale={locale} />
          </ol>
        </div>
      )}
      {!data.me && <p className="text-sm text-gray-600">{t('leaderboard.notRanked')}</p>}
    </section>
  );
}

const MEDALS: Record<number, string> = {
  1: 'bg-marigold text-ink',
  2: 'bg-gray-300 text-ink',
  3: 'bg-amber-700 text-white',
};

function Row({ entry, locale }: { entry: LeaderboardEntry; locale: string }) {
  const { t } = useTranslation();
  return (
    <li
      className={`flex items-center gap-3 px-4 py-3 ${entry.me ? 'bg-brand/10 font-semibold' : ''}`}
      aria-current={entry.me ? 'true' : undefined}
    >
      <span
        className={`font-display flex h-9 w-9 shrink-0 items-center justify-center rounded-full text-lg font-bold ${MEDALS[entry.rank] ?? 'bg-gray-100 text-gray-700'}`}
      >
        {formatNumber(entry.rank, locale, 0)}
      </span>
      <span className="flex-1">
        {entry.name}
        {entry.me && <span className="ms-2 text-sm text-brand">({t('leaderboard.you')})</span>}
        <span className="block text-sm font-normal text-gray-600">
          {[t(`leaderboard.type.${entry.type}`), entry.quartier && quartierName(t, entry.quartier)]
            .filter(Boolean)
            .join(' · ')}
        </span>
      </span>
      <span>{t('leaderboard.points', { count: entry.points })}</span>
    </li>
  );
}
