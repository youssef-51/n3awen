import clsx from 'clsx';
import type { ReactNode } from 'react';

const ACCENTS = ['bg-brand', 'bg-marigold', 'bg-majorelle', 'bg-ink'];

/** Un indicateur : valeur en grand, libellé dessous, liseré de couleur selon sa position. */
export function StatTile({
  label,
  value,
  hint,
  index = 0,
}: {
  label: string;
  value: ReactNode;
  hint?: ReactNode;
  index?: number;
}) {
  return (
    <div className="relative overflow-hidden rounded-2xl border border-gray-200 bg-white p-4 ps-6 shadow-sm">
      <span
        aria-hidden="true"
        className={clsx('absolute inset-y-0 start-0 w-2', ACCENTS[index % ACCENTS.length])}
      />
      <p className="font-display text-4xl font-bold text-ink">{value}</p>
      <p className="mt-1 text-base text-gray-700">{label}</p>
      {hint && <p className="mt-1 text-sm text-gray-500">{hint}</p>}
    </div>
  );
}
