import type { ComponentType, ReactNode, SVGProps } from 'react';

/** État vide : une illustration et une phrase qui dit quoi faire ensuite. */
export function EmptyState({
  Art,
  message,
  action,
}: {
  Art: ComponentType<SVGProps<SVGSVGElement>>;
  message: string;
  action?: ReactNode;
}) {
  return (
    <div className="flex flex-col items-center gap-3 rounded-3xl border-2 border-dashed border-gray-300 bg-white p-8 text-center">
      <Art aria-hidden="true" className="h-28 w-28" />
      <p className="max-w-prose text-base text-gray-700">{message}</p>
      {action}
    </div>
  );
}
