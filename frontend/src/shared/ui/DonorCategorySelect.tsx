import { forwardRef, type SelectHTMLAttributes } from 'react';
import { useTranslation } from 'react-i18next';

/** Catégories de donateur (CDC US-01), dans l'ordre d'affichage. Les mêmes que l'énumération DonorCategory du serveur. */
export const DONOR_CATEGORIES = [
  'RESTAURANT',
  'BOULANGERIE',
  'TRAITEUR',
  'SUPERMARCHE',
  'HOTEL',
  'AUTRE',
] as const;
export type DonorCategory = (typeof DONOR_CATEGORIES)[number];

interface Props extends SelectHTMLAttributes<HTMLSelectElement> {
  label: string;
  error?: string;
}

/** « Vous êtes » : liste des catégories de donateur, avec une première ligne vide qui force un choix. */
export const DonorCategorySelect = forwardRef<HTMLSelectElement, Props>(
  function DonorCategorySelect({ label, error, id = 'donorCategory', ...rest }, ref) {
    const { t } = useTranslation();
    return (
      <div className="space-y-1">
        <label htmlFor={id} className="block text-base font-semibold text-ink">
          {label}
        </label>
        <select
          id={id}
          ref={ref}
          aria-invalid={error ? true : undefined}
          aria-describedby={error ? `${id}-error` : undefined}
          className="min-h-12 w-full rounded-xl border border-gray-300 bg-white px-3 text-base focus-visible:border-brand focus-visible:outline-2 focus-visible:outline-offset-1 focus-visible:outline-majorelle"
          {...rest}
        >
          <option value="">{t('donorCategory.choose')}</option>
          {DONOR_CATEGORIES.map((category) => (
            <option key={category} value={category}>
              {t(`donorCategory.${category}`)}
            </option>
          ))}
        </select>
        {error && (
          <p id={`${id}-error`} role="alert" className="text-base text-red-600">
            {error}
          </p>
        )}
      </div>
    );
  },
);
