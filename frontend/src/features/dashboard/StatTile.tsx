import type { ReactNode } from 'react';

/** Un indicateur : valeur en grand, libellé dessous. */
export function StatTile({
  label,
  value,
  hint,
}: {
  label: string;
  value: ReactNode;
  hint?: ReactNode;
}) {
  return (
    <div className="rounded-xl border border-gray-200 p-4">
      <p className="text-3xl font-bold text-brand-dark">{value}</p>
      <p className="mt-1 text-base text-gray-700">{label}</p>
      {hint && <p className="mt-1 text-sm text-gray-500">{hint}</p>}
    </div>
  );
}
