import { Link, useLocation } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import { useSession } from '../shared/auth/session';
import {
  StepCollect,
  StepPublish,
  StepReserve,
  ZelligeWatermark,
} from '../features/home/illustrations';

/**
 * Bandeau d'accueil des espaces connectés : un mot pour le rôle, une action principale et une illustration.
 * Décoratif en dehors du texte et du lien : l'illustration est cachée aux lecteurs d'écran.
 */
/** Pages « d'accueil » de chaque espace : ailleurs, le bandeau prendrait la place du contenu. */
const HUBS = [
  '/dashboard',
  '/me/donations',
  '/me/reservations',
  '/donations',
  '/admin/associations',
];

export function RoleBanner() {
  const { t } = useTranslation();
  const role = useSession((s) => s.role);
  const { pathname } = useLocation();
  if (!role || !HUBS.includes(pathname)) return null;

  const content = {
    DONOR: { Art: StepPublish, to: '/donations/new', cta: t('donation.postTitle') },
    ASSOCIATION: { Art: StepReserve, to: '/donations', cta: t('map.title') },
    ADMIN: { Art: StepCollect, to: '/admin/associations', cta: t('admin.navToValidate') },
  }[role];
  const key = role.toLowerCase();

  return (
    <div className="relative overflow-hidden bg-ink text-white">
      <ZelligeWatermark className="absolute inset-0" />
      <div className="relative mx-auto flex max-w-6xl items-center justify-between gap-6 px-4 py-6 sm:py-8">
        <div>
          <p className="font-display text-2xl font-bold sm:text-3xl">{t(`banner.${key}Title`)}</p>
          <p className="mt-1 max-w-prose text-base text-white/85">{t(`banner.${key}Text`)}</p>
          <Link
            to={content.to}
            className="mt-4 inline-flex min-h-11 items-center rounded-full bg-marigold px-5 py-2 text-base font-semibold text-ink hover:bg-amber-400 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-white"
          >
            {content.cta}
          </Link>
        </div>
        <content.Art aria-hidden="true" className="hidden h-32 w-32 shrink-0 sm:block" />
      </div>
    </div>
  );
}
