import { useState } from 'react';
import { useForm } from 'react-hook-form';
import { zodResolver } from '@hookform/resolvers/zod';
import { useMutation } from '@tanstack/react-query';
import { z } from 'zod';
import type { TFunction } from 'i18next';
import { useTranslation } from 'react-i18next';
import { cancelDonation, updateDonation } from '../../shared/api/donations';
import { apiErrorCode } from '../../shared/api/errors';
import type { MyDonation } from '../../shared/api/myDonations';
import { Button } from '../../shared/ui/Button';
import { Field } from '../../shared/ui/Field';
import type { Storage } from './allergens';
import { DonationOptionsFields } from './DonationOptionsFields';

/** Même contrôle que « Poster un don » : titre, quantité et heure limite dans le futur. */
const schema = z.object({
  title: z.string().min(1, 'errors.required').max(150),
  quantity: z.coerce.number().int().min(1, 'errors.quantity'),
  expireAt: z
    .string()
    .min(1, 'errors.required')
    .refine((v) => new Date(v).getTime() > Date.now(), 'errors.future'),
});
type FormInput = z.input<typeof schema>;
type FormValues = z.output<typeof schema>;

/** Date ISO -> valeur d'un champ datetime-local (heure locale, sans fuseau). */
export function toLocalInput(iso: string) {
  const d = new Date(iso);
  const pad = (n: number) => String(n).padStart(2, '0');
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}T${pad(d.getHours())}:${pad(d.getMinutes())}`;
}

function errorMessage(error: unknown, t: TFunction) {
  const code = apiErrorCode(error);
  return (code && t(`apiErrors.${code}`, { defaultValue: '' })) || t('apiErrors.UNKNOWN');
}

/**
 * Actions du donateur sur un don disponible (US-12, US-09) : modifier titre, quantité, heure limite, conservation
 * et allergènes, ou annuler le don après confirmation. onDone relit « Mes dons » ; onNotice affiche le résultat en haut de la page.
 */
export function DonationActions({
  donation,
  onDone,
  onNotice,
}: {
  donation: MyDonation;
  onDone: () => void;
  onNotice: (message: string) => void;
}) {
  const { t } = useTranslation();
  const [mode, setMode] = useState<'idle' | 'editing' | 'confirming-cancel'>('idle');
  const [serverError, setServerError] = useState<string | null>(null);
  // Conservation et allergènes : repliés, sauf si le don en déclare déjà.
  const [storage, setStorage] = useState<Storage | ''>(donation.storage ?? '');
  const [allergens, setAllergens] = useState<string[]>(donation.allergens ?? []);
  const [showOptions, setShowOptions] = useState(
    Boolean(donation.storage) || (donation.allergens?.length ?? 0) > 0,
  );

  const {
    register,
    handleSubmit,
    formState: { errors },
  } = useForm<FormInput, unknown, FormValues>({
    resolver: zodResolver(schema),
    defaultValues: {
      title: donation.title,
      quantity: donation.quantity,
      expireAt: toLocalInput(donation.expireAt ?? new Date().toISOString()),
    },
  });

  const save = useMutation({
    mutationFn: (values: FormValues) =>
      updateDonation(donation.id ?? '', {
        title: values.title,
        quantity: values.quantity,
        expireAt: new Date(values.expireAt).toISOString(),
        ...(storage && { storage }),
        // Toujours envoyée : une liste vide veut dire « tous retirés », une liste absente laisserait l'ancienne.
        allergens,
      }),
    onSuccess: () => {
      onNotice(t('myDonations.saved'));
      setMode('idle');
      onDone();
    },
    onError: (e) => {
      setServerError(errorMessage(e, t));
      onDone(); // le don vient peut-être d'être réservé : on relit son statut
    },
  });

  const cancel = useMutation({
    mutationFn: () => cancelDonation(donation.id ?? ''),
    onSuccess: () => {
      onNotice(t('myDonations.cancelledNotice'));
      onDone();
    },
    onError: (e) => {
      setServerError(errorMessage(e, t));
      setMode('idle');
      onDone();
    },
  });

  if (mode === 'editing') {
    return (
      <form
        className="mt-3 space-y-3 rounded-lg bg-gray-50 p-3"
        noValidate
        onSubmit={handleSubmit((values) => {
          setServerError(null);
          save.mutate(values);
        })}
      >
        <Field
          label={t('donation.title')}
          error={errors.title && t(errors.title.message ?? '')}
          {...register('title')}
        />
        <Field
          label={t('donation.quantity')}
          type="number"
          inputMode="numeric"
          min={1}
          error={errors.quantity && t(errors.quantity.message ?? '')}
          {...register('quantity')}
        />
        <Field
          label={t('donation.expireAt')}
          type="datetime-local"
          error={errors.expireAt && t(errors.expireAt.message ?? '')}
          {...register('expireAt')}
        />
        <button
          type="button"
          aria-expanded={showOptions}
          className="text-base font-medium text-brand underline"
          onClick={() => setShowOptions((open) => !open)}
        >
          {showOptions ? t('donation.hideOptions') : t('donation.showOptions')}
        </button>
        {showOptions && (
          <DonationOptionsFields
            idPrefix={`edit-${donation.id}`}
            storage={storage}
            allergens={allergens}
            onStorageChange={setStorage}
            onAllergensChange={setAllergens}
            allowClearStorage={false}
          />
        )}
        {serverError && (
          <p role="alert" className="text-base text-red-600">
            {serverError}
          </p>
        )}
        <div className="flex gap-2">
          <Button type="submit" disabled={save.isPending}>
            {save.isPending ? t('myDonations.saving') : t('myDonations.save')}
          </Button>
          <button
            type="button"
            className="px-3 text-gray-700 underline"
            onClick={() => {
              setServerError(null);
              setMode('idle');
            }}
          >
            {t('myDonations.close')}
          </button>
        </div>
      </form>
    );
  }

  if (mode === 'confirming-cancel') {
    return (
      <div className="mt-3 space-y-3 rounded-lg bg-red-50 p-3">
        <p className="text-base text-red-800">{t('myDonations.cancelConfirm')}</p>
        <div className="flex gap-2">
          <Button type="button" disabled={cancel.isPending} onClick={() => cancel.mutate()}>
            {cancel.isPending ? t('myDonations.cancelling') : t('myDonations.cancelYes')}
          </Button>
          <button
            type="button"
            className="px-3 text-gray-700 underline"
            onClick={() => setMode('idle')}
          >
            {t('myDonations.cancelNo')}
          </button>
        </div>
      </div>
    );
  }

  return (
    <div className="mt-3">
      {serverError && (
        <p role="alert" className="mb-2 text-base text-red-600">
          {serverError}
        </p>
      )}
      <div className="flex gap-4">
        <button
          type="button"
          className="font-medium text-brand underline"
          onClick={() => {
            setServerError(null);
            setMode('editing');
          }}
        >
          {t('myDonations.edit')}
        </button>
        <button
          type="button"
          className="font-medium text-red-700 underline"
          onClick={() => {
            setServerError(null);
            setMode('confirming-cancel');
          }}
        >
          {t('myDonations.cancel')}
        </button>
      </div>
    </div>
  );
}
