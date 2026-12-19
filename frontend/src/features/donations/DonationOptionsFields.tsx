import { useTranslation } from 'react-i18next';
import { ALLERGENS, STORAGES, type Storage } from './allergens';

/**
 * Conservation et allergènes d'un don (US-09), partagés par « Poster un don » et la modification d'un don.
 * Les allergènes déjà enregistrés mais absents de la liste proposée restent affichés pour pouvoir être retirés.
 * allowClearStorage : « Ne pas préciser » n'a de sens qu'à la création (le serveur ne sait pas effacer la conservation).
 */
export function DonationOptionsFields({
  idPrefix,
  storage,
  allergens,
  onStorageChange,
  onAllergensChange,
  allowClearStorage,
}: {
  idPrefix: string;
  storage: Storage | '';
  allergens: string[];
  onStorageChange: (storage: Storage | '') => void;
  onAllergensChange: (allergens: string[]) => void;
  allowClearStorage: boolean;
}) {
  const { t } = useTranslation();
  const known: readonly string[] = ALLERGENS;
  const extras = allergens.filter((a) => !known.includes(a));

  return (
    <div className="space-y-4 rounded-2xl border border-gray-200 bg-white p-4 shadow-sm">
      <fieldset className="space-y-1">
        <legend className="text-base font-medium">{t('donation.storage')}</legend>
        {STORAGES.map((value) => (
          <label key={value} className="flex items-center gap-2 text-base">
            <input
              type="radio"
              name={`${idPrefix}-storage`}
              checked={storage === value}
              onChange={() => onStorageChange(value)}
            />
            {t(`detail.storages.${value}`)}
          </label>
        ))}
        {allowClearStorage && storage && (
          <button
            type="button"
            className="text-sm text-gray-700 underline"
            onClick={() => onStorageChange('')}
          >
            {t('donation.storageClear')}
          </button>
        )}
      </fieldset>
      <fieldset className="space-y-1">
        <legend className="text-base font-medium">{t('donation.allergens')}</legend>
        <p className="text-sm text-gray-600">{t('donation.allergensHint')}</p>
        <div className="grid grid-cols-2 gap-1">
          {[...ALLERGENS, ...extras].map((value) => (
            <label key={value} className="flex items-center gap-2 text-base">
              <input
                type="checkbox"
                checked={allergens.includes(value)}
                onChange={(e) =>
                  onAllergensChange(
                    e.target.checked ? [...allergens, value] : allergens.filter((a) => a !== value),
                  )
                }
              />
              {t(`allergens.${value}`, { defaultValue: value })}
            </label>
          ))}
        </div>
      </fieldset>
    </div>
  );
}
