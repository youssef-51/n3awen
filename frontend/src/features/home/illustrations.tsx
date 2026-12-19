import type { SVGProps } from 'react';

/**
 * Illustrations originales de l'accueil (SVG, sans image à charger). Décoratives : le sens est porté par le texte
 * voisin, sauf la scène principale qui reçoit un label.
 */

const INK = '#0c3b2e';
const BRAND = '#0e7c5b';
const MARIGOLD = '#f2b01e';
const MAJORELLE = '#2e40c9';
const MIST = '#eef5f1';

type Props = SVGProps<SVGSVGElement>;

/** Motif de zellige : une étoile à huit branches (deux carrés, l'un tourné de 45°), répétée. */
export function ZelligePattern({
  id,
  stroke,
  opacity = 1,
}: {
  id: string;
  stroke: string;
  opacity?: number;
}) {
  return (
    <pattern id={id} width="40" height="40" patternUnits="userSpaceOnUse">
      <path
        d="M8 8h24v24H8z M20 3l17 17-17 17L3 20z"
        fill="none"
        stroke={stroke}
        strokeOpacity={opacity}
        strokeWidth="1.2"
      />
      <circle cx="20" cy="20" r="2.2" fill={stroke} fillOpacity={opacity} />
    </pattern>
  );
}

/** Bandeau de zellige, pour séparer deux sections. */
export function ZelligeBand({ className }: { className?: string }) {
  return (
    <svg
      aria-hidden="true"
      className={className}
      width="100%"
      height="40"
      preserveAspectRatio="none"
    >
      <defs>
        <ZelligePattern id="band-zellige" stroke={BRAND} opacity={0.55} />
      </defs>
      <rect width="100%" height="40" fill="url(#band-zellige)" />
    </svg>
  );
}

/** Étoile de zellige en filigrane, pour les fonds sombres. */
export function ZelligeWatermark({ className }: { className?: string }) {
  return (
    <svg aria-hidden="true" className={className} width="100%" height="100%">
      <defs>
        <ZelligePattern id="watermark-zellige" stroke="#ffffff" opacity={0.1} />
      </defs>
      <rect width="100%" height="100%" fill="url(#watermark-zellige)" />
    </svg>
  );
}

/**
 * Scène principale : sous une arche marocaine ornée de zellige, un tajine, un panier de pain et des oranges ; au-dessus,
 * un repère de carte entouré de cercles de proximité, avec les associations proches.
 */
export function HeroScene({ label, ...props }: Props & { label: string }) {
  return (
    <svg viewBox="0 0 400 500" role="img" aria-label={label} {...props}>
      <defs>
        <ZelligePattern id="hero-zellige" stroke={MARIGOLD} opacity={0.55} />
      </defs>
      {/* arche : cadre sombre orné, puis fond clair */}
      <path d="M20 500V240C20 130 110 50 200 8C290 50 380 130 380 240V500Z" fill={INK} />
      <path
        d="M20 500V240C20 130 110 50 200 8C290 50 380 130 380 240V500Z"
        fill="url(#hero-zellige)"
      />
      <path d="M52 500V245C52 150 128 80 200 44C272 80 348 150 348 245V500Z" fill={MIST} />
      <circle cx="200" cy="196" r="84" fill="#fde9b0" />
      {/* cercles de proximité et associations */}
      <ellipse
        cx="200"
        cy="262"
        rx="40"
        ry="9"
        fill="none"
        stroke={BRAND}
        strokeOpacity="0.55"
        strokeWidth="2"
      />
      <ellipse
        cx="200"
        cy="262"
        rx="82"
        ry="18"
        fill="none"
        stroke={BRAND}
        strokeOpacity="0.35"
        strokeWidth="2"
      />
      <ellipse
        cx="200"
        cy="262"
        rx="124"
        ry="27"
        fill="none"
        stroke={BRAND}
        strokeOpacity="0.2"
        strokeWidth="2"
      />
      <circle cx="126" cy="270" r="6" fill={MARIGOLD} stroke={INK} strokeWidth="2" />
      <circle cx="284" cy="256" r="6" fill={MARIGOLD} stroke={INK} strokeWidth="2" />
      <circle cx="232" cy="286" r="6" fill={MARIGOLD} stroke={INK} strokeWidth="2" />
      {/* repère de carte */}
      <path
        d="M200 128c-19 0-34 15-34 34 0 26 34 58 34 58s34-32 34-58c0-19-15-34-34-34z"
        fill={BRAND}
        stroke={INK}
        strokeWidth="3"
      />
      <circle cx="200" cy="162" r="12" fill="#fff" />
      {/* table */}
      <rect x="52" y="404" width="296" height="96" fill="#b9833f" />
      <rect x="52" y="404" width="296" height="10" fill="#9c6b2f" />
      {/* tajine */}
      <path d="M70 404Q70 376 120 376Q170 376 170 404Z" fill="#e07b4f" />
      <path d="M86 376Q120 316 154 376Z" fill="#c2542d" />
      <circle cx="120" cy="316" r="8" fill="#c2542d" stroke={INK} strokeWidth="2" />
      <path d="M78 392h84" stroke={MAJORELLE} strokeWidth="4" strokeDasharray="6 5" />
      {/* panier de pain */}
      <rect
        x="252"
        y="286"
        width="22"
        height="86"
        rx="11"
        transform="rotate(-16 263 329)"
        fill="#d9953a"
      />
      <rect
        x="284"
        y="278"
        width="22"
        height="92"
        rx="11"
        transform="rotate(4 295 324)"
        fill="#e2a04a"
      />
      <rect
        x="314"
        y="288"
        width="22"
        height="84"
        rx="11"
        transform="rotate(20 325 330)"
        fill="#d9953a"
      />
      <path
        d="M257 310l12 4M289 300l12 2M320 312l10-4"
        stroke="#fff"
        strokeOpacity="0.55"
        strokeWidth="2"
      />
      <path d="M222 404L236 358H340L354 404Z" fill="#c99a52" stroke="#a97b38" strokeWidth="2" />
      <path d="M230 376h116M226 390h124" stroke="#a97b38" strokeWidth="2" />
      {/* oranges */}
      <circle cx="190" cy="392" r="13" fill="#ee7a22" />
      <circle cx="210" cy="396" r="13" fill="#f08a2c" />
      <path d="M190 380c6-8 12-8 14-6-2 6-8 8-14 6z" fill="#2f9e5f" />
    </svg>
  );
}

function Disc({ children, ...props }: Props) {
  return (
    <svg viewBox="0 0 120 120" aria-hidden="true" {...props}>
      <circle cx="60" cy="60" r="58" fill={MIST} />
      {children}
    </svg>
  );
}

/** Étape 1 : le donateur publie, depuis son téléphone, avec une photo. */
export function StepPublish(props: Props) {
  return (
    <Disc {...props}>
      <rect x="38" y="14" width="44" height="92" rx="8" fill={INK} />
      <rect x="43" y="24" width="34" height="72" rx="3" fill="#fff" />
      <rect x="48" y="30" width="24" height="24" rx="3" fill="#fde9b0" />
      <ellipse cx="60" cy="43" rx="9" ry="5" fill="#d9953a" />
      <rect x="48" y="60" width="24" height="4" rx="2" fill="#cfe3d8" />
      <rect x="48" y="68" width="16" height="4" rx="2" fill="#cfe3d8" />
      <rect x="48" y="80" width="24" height="10" rx="5" fill={BRAND} />
      <circle cx="90" cy="30" r="14" fill={MARIGOLD} stroke={INK} strokeWidth="2.5" />
      <path d="M90 24v12M84 30h12" stroke={INK} strokeWidth="3" strokeLinecap="round" />
    </Disc>
  );
}

/** Étape 2 : les associations proches sont prévenues, la première réserve (15 minutes). */
export function StepReserve(props: Props) {
  return (
    <Disc {...props}>
      <circle
        cx="60"
        cy="68"
        r="44"
        fill="none"
        stroke={BRAND}
        strokeOpacity="0.3"
        strokeWidth="2"
      />
      <circle
        cx="60"
        cy="68"
        r="28"
        fill="none"
        stroke={BRAND}
        strokeOpacity="0.5"
        strokeWidth="2"
      />
      <path
        d="M60 42c-9 0-16 7-16 16 0 12 16 28 16 28s16-16 16-28c0-9-7-16-16-16z"
        fill={BRAND}
        stroke={INK}
        strokeWidth="2.5"
      />
      <circle cx="60" cy="58" r="5" fill="#fff" />
      <circle cx="28" cy="56" r="5" fill={MARIGOLD} stroke={INK} strokeWidth="2" />
      <circle cx="94" cy="72" r="5" fill={MARIGOLD} stroke={INK} strokeWidth="2" />
      <circle cx="40" cy="96" r="5" fill={MARIGOLD} stroke={INK} strokeWidth="2" />
      <circle cx="92" cy="26" r="15" fill={INK} />
      <path
        d="M92 17v10l7 4"
        stroke="#fff"
        strokeWidth="3"
        strokeLinecap="round"
        strokeLinejoin="round"
        fill="none"
      />
    </Disc>
  );
}

/** Étape 3 : la collecte est confirmée par un code QR. */
export function StepCollect(props: Props) {
  const corner = (x: number, y: number) => (
    <>
      <rect x={x} y={y} width="16" height="16" fill={INK} />
      <rect x={x + 3} y={y + 3} width="10" height="10" fill="#fff" />
      <rect x={x + 5.5} y={y + 5.5} width="5" height="5" fill={INK} />
    </>
  );
  return (
    <Disc {...props}>
      <rect x="20" y="26" width="64" height="64" rx="5" fill="#fff" stroke={INK} strokeWidth="3" />
      {corner(26, 32)}
      {corner(58, 32)}
      {corner(26, 64)}
      <path
        d="M46 36h6v6h-6zM46 50h6v6h-6zM58 54h6v6h-6zM68 62h6v6h-6zM56 70h6v6h-6zM68 78h6v6h-6zM46 78h6v6h-6z"
        fill={INK}
      />
      <circle cx="88" cy="84" r="19" fill={BRAND} stroke="#fff" strokeWidth="3" />
      <path
        d="M79 84l6 6 11-13"
        stroke="#fff"
        strokeWidth="4.5"
        strokeLinecap="round"
        strokeLinejoin="round"
        fill="none"
      />
    </Disc>
  );
}

/** Pastilles de garanties (40 px). */
export function TrustShield(props: Props) {
  return (
    <svg viewBox="0 0 40 40" aria-hidden="true" {...props}>
      <path
        d="M20 4l13 5v10c0 8-5.5 14-13 17C12.5 33 7 27 7 19V9z"
        fill={MIST}
        stroke={INK}
        strokeWidth="2.2"
      />
      <path
        d="M14 20l4.500 4.500L27 15"
        stroke={BRAND}
        strokeWidth="3"
        strokeLinecap="round"
        strokeLinejoin="round"
        fill="none"
      />
    </svg>
  );
}

export function TrustQr(props: Props) {
  return (
    <svg viewBox="0 0 40 40" aria-hidden="true" {...props}>
      <rect x="5" y="5" width="12" height="12" rx="2" fill={MIST} stroke={INK} strokeWidth="2.2" />
      <rect x="23" y="5" width="12" height="12" rx="2" fill={MIST} stroke={INK} strokeWidth="2.2" />
      <rect x="5" y="23" width="12" height="12" rx="2" fill={MIST} stroke={INK} strokeWidth="2.2" />
      <path d="M23 23h5v5h-5zM30 30h5v5h-5zM30 23h5v3h-5z" fill={BRAND} />
    </svg>
  );
}

export function TrustLock(props: Props) {
  return (
    <svg viewBox="0 0 40 40" aria-hidden="true" {...props}>
      <rect x="8" y="17" width="24" height="17" rx="4" fill={MIST} stroke={INK} strokeWidth="2.2" />
      <path d="M13 17v-4a7 7 0 0114 0v4" fill="none" stroke={INK} strokeWidth="2.2" />
      <circle cx="20" cy="25" r="2.8" fill={BRAND} />
    </svg>
  );
}
