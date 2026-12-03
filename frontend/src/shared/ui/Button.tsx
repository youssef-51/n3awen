import clsx from 'clsx';
import type { ButtonHTMLAttributes } from 'react';

type Variant = 'primary' | 'outline';

/** Bouton mobile-first : hauteur ≥ 48 px, texte ≥ 16 px (charte CDC 15.3). */
export function Button({
  variant = 'primary',
  className,
  ...props
}: ButtonHTMLAttributes<HTMLButtonElement> & { variant?: Variant }) {
  return (
    <button
      {...props}
      className={clsx(
        'min-h-12 w-full rounded-lg px-4 text-base font-semibold disabled:opacity-50',
        variant === 'primary' && 'bg-brand text-white hover:bg-brand-dark',
        variant === 'outline' && 'border border-brand text-brand',
        className,
      )}
    />
  );
}
