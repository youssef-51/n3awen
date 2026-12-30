import type { ReactNode } from 'react';
import { useTranslation } from 'react-i18next';
import logo from '../../assets/brand/logo.png';
import { HeroScene, ZelligeWatermark } from '../home/illustrations';

/**
 * Page de connexion et d'inscription : le formulaire à droite, et à gauche (écrans larges) ce que N3awen apporte.
 * Sur mobile, seul le formulaire s'affiche, précédé d'une ligne d'accroche.
 */
export function AuthLayout({ children }: { children: ReactNode }) {
  const { t } = useTranslation();
  const points = ['panelPoint1', 'panelPoint2', 'panelPoint3'];

  return (
    <div className="grid min-h-[calc(100vh-4rem)] md:grid-cols-2">
      <aside className="relative hidden overflow-hidden bg-ink text-white md:block">
        <ZelligeWatermark className="absolute inset-0" />
        <div className="relative flex h-full flex-col justify-center gap-8 p-10 lg:p-14">
          <p className="font-display text-4xl leading-tight font-bold lg:text-5xl">
            {t('auth.panelTitle')}
          </p>
          <ul className="space-y-3 text-lg text-white/90">
            {points.map((key) => (
              <li key={key} className="flex gap-3">
                <span
                  aria-hidden="true"
                  className="mt-2.5 h-2.5 w-2.5 shrink-0 rounded-full bg-marigold"
                />
                {t(`auth.${key}`)}
              </li>
            ))}
          </ul>
          <HeroScene label={t('home.heroAlt')} className="w-56 self-end lg:w-72" />
        </div>
      </aside>
      <div className="flex items-start justify-center bg-mist px-4 py-8 sm:items-center sm:py-12">
        <div className="w-full max-w-md">
          <img src={logo} alt="N3awen" className="mx-auto mb-5 h-28 w-auto" />
          <p className="font-display mb-4 text-center text-lg font-semibold text-ink md:hidden">
            {t('auth.panelTitle')}
          </p>
          <div className="rounded-3xl border border-gray-200 bg-white p-6 shadow-sm sm:p-8">
            {children}
          </div>
        </div>
      </div>
    </div>
  );
}
