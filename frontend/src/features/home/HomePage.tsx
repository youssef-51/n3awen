import { useQuery } from '@tanstack/react-query';
import { Link } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import logo from '../../assets/brand/logo.png';
import { getLatestDonations, getPublicImpact } from '../../shared/api/stats';
import { quartierName } from '../../shared/i18n/quartier';
import {
  HeroScene,
  StepCollect,
  StepPublish,
  StepReserve,
  TrustLock,
  TrustQr,
  TrustShield,
  ZelligeBand,
  ZelligeWatermark,
} from './illustrations';

const REFRESH_MS = 60_000; // le serveur met ces totaux en cache une minute

const FOCUS =
  'focus-visible:outline-2 focus-visible:outline-offset-4 focus-visible:outline-majorelle';
const BUTTON = `inline-flex min-h-12 items-center justify-center rounded-full px-6 py-3 text-base font-semibold ${FOCUS}`;
const BUTTON_PRIMARY = `${BUTTON} bg-brand text-white hover:bg-brand-dark`;
const BUTTON_OUTLINE = `${BUTTON} border-2 border-ink text-ink hover:bg-mist`;
const SECTION = 'mx-auto max-w-6xl px-6';

/** Couleur du point d'un type de don (le nom du type est toujours écrit à côté : la couleur n'est qu'un repère). */
const TYPE_COLOR: Record<string, string> = {
  PLAT: 'bg-marigold',
  PAIN: 'bg-amber-700',
  FRUIT: 'bg-orange-500',
  PACK: 'bg-majorelle',
  AUTRE: 'bg-gray-500',
};

function Check() {
  return (
    <svg aria-hidden="true" viewBox="0 0 20 20" className="mt-1 h-5 w-5 shrink-0 text-brand">
      <path
        d="M4 10.5l4 4 8-9"
        fill="none"
        stroke="currentColor"
        strokeWidth="2.5"
        strokeLinecap="round"
        strokeLinejoin="round"
      />
    </svg>
  );
}

/**
 * Accueil du visiteur (N3W-62) : ce que fait N3awen, comment ça marche, l'impact cumulé, les derniers dons et les
 * deux parcours (donateur, association). Aucune donnée personnelle. Un utilisateur connecté n'arrive jamais ici :
 * « / » le renvoie vers sa page (voir App). Si l'impact ou les derniers dons ne se chargent pas, la section manque
 * mais l'accueil reste utilisable.
 */
export default function HomePage() {
  const { t, i18n } = useTranslation();
  const number = new Intl.NumberFormat(i18n.language, { maximumFractionDigits: 0 });

  const impact = useQuery({
    queryKey: ['public-impact'],
    queryFn: getPublicImpact,
    refetchInterval: REFRESH_MS,
  });
  const latest = useQuery({
    queryKey: ['public-latest-donations'],
    queryFn: getLatestDonations,
    refetchInterval: REFRESH_MS,
  });

  const counters = impact.data && [
    { label: t('dashboard.kg'), value: impact.data.totalKg },
    { label: t('dashboard.meals'), value: impact.data.mealsEstimate },
    { label: t('dashboard.co2'), value: impact.data.co2SavedKg },
    { label: t('dashboard.donations'), value: impact.data.donationsCount },
  ];

  const steps = [
    { Illustration: StepPublish, title: t('home.step1Title'), text: t('home.step1Text') },
    { Illustration: StepReserve, title: t('home.step2Title'), text: t('home.step2Text') },
    { Illustration: StepCollect, title: t('home.step3Title'), text: t('home.step3Text') },
  ];

  const trust = [
    { Icon: TrustShield, title: t('home.trust1Title'), text: t('home.trust1Text') },
    { Icon: TrustQr, title: t('home.trust2Title'), text: t('home.trust2Text') },
    { Icon: TrustLock, title: t('home.trust3Title'), text: t('home.trust3Text') },
  ];

  return (
    <div className="text-gray-800">
      <section className={`${SECTION} grid items-center gap-10 py-12 md:grid-cols-2 md:py-20`}>
        <div>
          <h1 className="font-display text-4xl leading-[1.08] font-bold tracking-tight text-ink sm:text-5xl lg:text-6xl rtl:leading-[1.35]">
            {t('home.heroTitle')}
          </h1>
          <p className="mt-5 max-w-prose text-lg leading-relaxed text-gray-700">
            {t('home.heroText')}
          </p>
          <div className="mt-8 flex flex-wrap gap-3">
            <Link to="/register" className={BUTTON_PRIMARY}>
              {t('home.ctaDonate')}
            </Link>
            <Link to="/register" className={BUTTON_OUTLINE}>
              {t('home.ctaAssociation')}
            </Link>
          </div>
          <p className="mt-5 text-base text-gray-600">
            {t('home.haveAccount')}{' '}
            <Link to="/login" className={`font-semibold text-brand underline ${FOCUS}`}>
              {t('auth.login')}
            </Link>
          </p>
        </div>
        <HeroScene label={t('home.heroAlt')} className="mx-auto w-full max-w-xs md:max-w-md" />
      </section>

      <ZelligeBand />

      <section aria-labelledby="home-how" className={`${SECTION} py-16`}>
        <h2 id="home-how" className="font-display text-3xl font-bold text-ink sm:text-4xl">
          {t('home.howTitle')}
        </h2>
        <ol className="mt-10 grid gap-10 md:grid-cols-3">
          {steps.map(({ Illustration, title, text }, index) => (
            <li key={title}>
              <div className="flex items-end gap-4">
                <Illustration className="h-28 w-28 shrink-0" />
                <span
                  aria-hidden="true"
                  className="font-display flex h-10 w-10 items-center justify-center rounded-full bg-ink text-lg font-bold text-white"
                >
                  {index + 1}
                </span>
              </div>
              <h3 className="font-display mt-5 text-xl font-bold text-ink">{title}</h3>
              <p className="mt-2 text-base leading-relaxed text-gray-700">{text}</p>
            </li>
          ))}
        </ol>
      </section>

      {counters && (
        <section
          aria-labelledby="home-impact"
          className="relative overflow-hidden bg-ink text-white"
        >
          <ZelligeWatermark className="absolute inset-0" />
          <div
            className={`${SECTION} relative grid items-center gap-8 py-16 md:grid-cols-[2fr_3fr]`}
          >
            <div>
              <h2 id="home-impact" className="font-display text-3xl font-bold sm:text-4xl">
                {t('home.impactTitle')}
              </h2>
              <p className="mt-3 text-base leading-relaxed text-white/85">{t('home.impactLive')}</p>
            </div>
            <dl className="grid grid-cols-2 gap-x-6 gap-y-8">
              {counters.map((counter) => (
                <div key={counter.label}>
                  <dd className="font-display text-4xl font-bold text-marigold sm:text-5xl">
                    {number.format(counter.value ?? 0)}
                  </dd>
                  <dt className="mt-1 text-base text-white/85">{counter.label}</dt>
                </div>
              ))}
            </dl>
          </div>
        </section>
      )}

      <section aria-labelledby="home-audiences" className={`${SECTION} py-16`}>
        <h2 id="home-audiences" className="sr-only">
          {t('home.audiencesTitle')}
        </h2>
        <div className="grid gap-6 md:grid-cols-2">
          <div className="rounded-3xl bg-mist p-8">
            <h3 className="font-display text-2xl font-bold text-ink">{t('home.donorTitle')}</h3>
            <p className="mt-3 text-base leading-relaxed text-gray-700">{t('home.donorText')}</p>
            <ul className="mt-5 space-y-2 text-base">
              {['donorPoint1', 'donorPoint2', 'donorPoint3'].map((key) => (
                <li key={key} className="flex gap-2">
                  <Check />
                  <span>{t(`home.${key}`)}</span>
                </li>
              ))}
            </ul>
            <Link to="/register" className={`${BUTTON_PRIMARY} mt-7`}>
              {t('home.donorCta')}
            </Link>
          </div>
          <div className="rounded-3xl border-2 border-ink p-8">
            <h3 className="font-display text-2xl font-bold text-ink">
              {t('home.associationTitle')}
            </h3>
            <p className="mt-3 text-base leading-relaxed text-gray-700">
              {t('home.associationText')}
            </p>
            <ul className="mt-5 space-y-2 text-base">
              {['associationPoint1', 'associationPoint2', 'associationPoint3'].map((key) => (
                <li key={key} className="flex gap-2">
                  <Check />
                  <span>{t(`home.${key}`)}</span>
                </li>
              ))}
            </ul>
            <Link to="/register" className={`${BUTTON_OUTLINE} mt-7`}>
              {t('home.associationCta')}
            </Link>
          </div>
        </div>
      </section>

      {latest.data && (
        <section aria-labelledby="home-latest" className={`${SECTION} pb-16`}>
          <h2 id="home-latest" className="font-display text-3xl font-bold text-ink sm:text-4xl">
            {t('home.latestTitle')}
          </h2>
          {latest.data.length === 0 ? (
            <p className="mt-4 text-base text-gray-600">{t('home.latestEmpty')}</p>
          ) : (
            <ul className="mt-6 divide-y divide-gray-200 border-y border-gray-200">
              {latest.data.map((donation) => (
                <li
                  key={`${donation.createdAt}-${donation.title}`}
                  className="flex items-center gap-4 py-4"
                >
                  <span
                    aria-hidden="true"
                    className={`h-3 w-3 shrink-0 rounded-full ${TYPE_COLOR[donation.type ?? 'AUTRE'] ?? 'bg-gray-500'}`}
                  />
                  <div>
                    <p className="text-lg font-semibold text-ink">{donation.title}</p>
                    <p className="text-base text-gray-600">
                      {[
                        donation.type ? t(`map.types.${donation.type}`) : null,
                        donation.quartier ? quartierName(t, donation.quartier) : null,
                        donation.createdAt
                          ? new Intl.DateTimeFormat(i18n.language, { dateStyle: 'medium' }).format(
                              new Date(donation.createdAt),
                            )
                          : null,
                      ]
                        .filter(Boolean)
                        .join(' · ')}
                    </p>
                  </div>
                </li>
              ))}
            </ul>
          )}
        </section>
      )}

      <section aria-label={t('home.trustLabel')} className="bg-mist py-14">
        <ul className={`${SECTION} grid gap-8 md:grid-cols-3`}>
          {trust.map(({ Icon, title, text }) => (
            <li key={title} className="flex gap-4">
              <Icon className="h-10 w-10 shrink-0" />
              <div>
                <h3 className="font-display text-lg font-bold text-ink">{title}</h3>
                <p className="mt-1 text-base leading-relaxed text-gray-700">{text}</p>
              </div>
            </li>
          ))}
        </ul>
      </section>

      <section className="bg-marigold py-16 text-center">
        <div className={SECTION}>
          <h2 className="font-display text-3xl font-bold text-ink sm:text-4xl">
            {t('home.finalTitle')}
          </h2>
          <p className="mx-auto mt-3 max-w-prose text-lg text-ink/90">{t('home.finalText')}</p>
          <Link to="/register" className={`${BUTTON} mt-8 bg-ink text-white hover:bg-black`}>
            {t('auth.register')}
          </Link>
        </div>
      </section>

      <footer className="flex flex-col items-center gap-2 px-6 py-8 text-center text-sm text-gray-600">
        <img src={logo} alt="N3awen" className="h-24 w-auto" />
        {t('home.footer')}
      </footer>
    </div>
  );
}
