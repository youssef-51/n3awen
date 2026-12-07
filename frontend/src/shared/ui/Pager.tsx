import { useTranslation } from 'react-i18next';
import { Button } from './Button';

/** Pagination « Précédent / Page x sur y / Suivant » des listes de l'historique. Rien à afficher pour une seule page. */
export function Pager({
  page,
  totalPages,
  onChange,
  disabled,
}: {
  page: number;
  totalPages: number;
  onChange: (page: number) => void;
  disabled?: boolean;
}) {
  const { t } = useTranslation();
  if (totalPages <= 1) return null;
  return (
    <nav aria-label={t('pager.label')} className="flex items-center justify-between gap-2">
      <Button
        type="button"
        variant="outline"
        disabled={disabled || page <= 0}
        onClick={() => onChange(page - 1)}
      >
        {t('pager.previous')}
      </Button>
      <span className="text-sm text-gray-600">
        {t('pager.page', { page: page + 1, total: totalPages })}
      </span>
      <Button
        type="button"
        variant="outline"
        disabled={disabled || page + 1 >= totalPages}
        onClick={() => onChange(page + 1)}
      >
        {t('pager.next')}
      </Button>
    </nav>
  );
}
