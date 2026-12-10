import { forwardRef } from 'react';
import type { SelectHTMLAttributes } from 'react';
import { useQuery } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { getQuartiers } from '../api/quartiers';
import { quartierName } from '../i18n/quartier';

interface QuartierSelectProps extends SelectHTMLAttributes<HTMLSelectElement> {
  label: string;
  /**
   * Valeur déjà enregistrée sur le compte. Si elle n'est pas dans la liste (compte créé quand le quartier se
   * saisissait librement), elle reste proposée pour ne pas être effacée sans le vouloir.
   */
  current?: string | null;
}

/**
 * Liste déroulante des quartiers de Marrakech (inscription et profil). Le quartier est facultatif : « Non précisé »
 * l'efface. La liste vient du serveur, qui la vérifie aussi : il n'y a qu'une seule liste.
 */
export const QuartierSelect = forwardRef<HTMLSelectElement, QuartierSelectProps>(
  function QuartierSelect({ label, current, id, ...props }, ref) {
    const { t } = useTranslation();
    const { data, isLoading } = useQuery({
      queryKey: ['quartiers'],
      queryFn: getQuartiers,
      staleTime: Infinity, // la liste ne change qu'avec une nouvelle version du serveur
    });
    // Les options doivent exister quand le formulaire pose sa valeur : on attend la liste avant d'afficher le champ.
    if (isLoading) return null;

    const list = data ?? [];
    const options = current && !list.includes(current) ? [...list, current] : list;
    const selectId = id ?? props.name;
    return (
      <div className="space-y-1">
        <label htmlFor={selectId} className="block text-base font-medium">
          {label}
        </label>
        <select
          id={selectId}
          ref={ref}
          className="min-h-12 w-full rounded-lg border border-gray-300 px-3 text-base"
          {...props}
        >
          <option value="">{t('profile.quartierNone')}</option>
          {options.map((q) => (
            <option key={q} value={q}>
              {quartierName(t, q)}
            </option>
          ))}
        </select>
      </div>
    );
  },
);
