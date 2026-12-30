import { useEffect, useState } from 'react';
import type { ChangeEvent } from 'react';
import { useForm } from 'react-hook-form';
import { zodResolver } from '@hookform/resolvers/zod';
import { z } from 'zod';
import { useTranslation } from 'react-i18next';
import { createDonation, uploadDonationPhoto } from '../../shared/api/donations';
import { apiErrorCode } from '../../shared/api/errors';
import { Button } from '../../shared/ui/Button';
import { StepPublish } from '../home/illustrations';
import { Field } from '../../shared/ui/Field';
import type { Storage } from './allergens';
import { DonationOptionsFields } from './DonationOptionsFields';

/** « Poster un don » : 3 champs obligatoires + certification d'hygiène (US-07, CDC 14.4). */
const DONATION_TYPES = ['PLAT', 'PAIN', 'FRUIT', 'PACK', 'AUTRE'] as const;

const schema = z.object({
  title: z.string().min(1, 'errors.required').max(150),
  quantity: z.coerce.number().int().min(1, 'errors.quantity'),
  expireAt: z
    .string()
    .min(1, 'errors.required')
    .refine((v) => new Date(v).getTime() > Date.now(), 'errors.future'),
  type: z.enum(DONATION_TYPES),
  hygieneCertified: z.literal(true, { message: 'errors.hygiene' }),
});
type FormInput = z.input<typeof schema>;
type FormValues = z.output<typeof schema>;

const PHOTO_TYPES = ['image/jpeg', 'image/png', 'image/webp'];
const PHOTO_MAX_BYTES = 5 * 1024 * 1024;

export default function PostDonationPage() {
  const { t } = useTranslation();
  const [published, setPublished] = useState(false);
  const [serverError, setServerError] = useState<string | null>(null);
  const [photo, setPhoto] = useState<File | null>(null);
  const [photoError, setPhotoError] = useState<string | null>(null);
  const [preview, setPreview] = useState<string | null>(null);
  // Options facultatives repliées par défaut : l'écran garde ses 3 champs obligatoires (US-07).
  const [showOptions, setShowOptions] = useState(false);
  const [storage, setStorage] = useState<Storage | ''>('');
  const [allergens, setAllergens] = useState<string[]>([]);

  // Aperçu local de la photo choisie ; libéré quand elle change.
  useEffect(() => {
    if (!photo) {
      setPreview(null);
      return;
    }
    const url = URL.createObjectURL(photo);
    setPreview(url);
    return () => URL.revokeObjectURL(url);
  }, [photo]);

  function onPhotoChange(event: ChangeEvent<HTMLInputElement>) {
    const file = event.target.files?.[0] ?? null;
    setPhotoError(null);
    if (file && !PHOTO_TYPES.includes(file.type)) {
      setPhoto(null);
      event.target.value = '';
      setPhotoError(t('errors.photoType'));
    } else if (file && file.size > PHOTO_MAX_BYTES) {
      setPhoto(null);
      event.target.value = '';
      setPhotoError(t('errors.photoSize'));
    } else {
      setPhoto(file);
    }
  }
  const {
    register,
    handleSubmit,
    reset,
    formState: { errors, isSubmitting },
  } = useForm<FormInput, unknown, FormValues>({
    resolver: zodResolver(schema),
    defaultValues: { type: 'PLAT' },
  });

  async function onSubmit(values: FormValues) {
    setServerError(null);
    try {
      // La photo part d'abord : le serveur la vérifie et renvoie la clé à joindre au don.
      const photoKey = photo ? (await uploadDonationPhoto(photo)).photoKey : undefined;
      await createDonation({
        title: values.title,
        quantity: values.quantity,
        expireAt: new Date(values.expireAt).toISOString(),
        type: values.type,
        hygieneCertified: true,
        ...(photoKey && { photoKey }),
        ...(storage && { storage }),
        ...(allergens.length > 0 && { allergens }),
      });
      reset();
      setPhoto(null);
      setStorage('');
      setAllergens([]);
      setShowOptions(false);
      setPublished(true);
    } catch (error) {
      const code = apiErrorCode(error);
      setServerError(
        (code && t(`apiErrors.${code}`, { defaultValue: '' })) || t('apiErrors.UNKNOWN'),
      );
    }
  }

  return (
    <div className="mx-auto grid max-w-4xl gap-6 p-4 py-8 md:grid-cols-[minmax(0,28rem)_1fr]">
      <form
        onSubmit={handleSubmit(onSubmit)}
        className="space-y-4 rounded-3xl border border-gray-200 bg-white p-6 shadow-sm sm:p-8"
        noValidate
      >
        <h1 className="text-3xl font-bold">{t('donation.postTitle')}</h1>
        {published && (
          <p role="status" className="rounded-lg bg-green-50 p-3 text-base text-brand-dark">
            {t('donation.published')}
          </p>
        )}
        <Field
          label={t('donation.title')}
          error={errors.title && t(errors.title.message ?? '')}
          {...register('title')}
        />
        <fieldset>
          <legend className="block text-base font-semibold text-ink">{t('donation.type')}</legend>
          <div className="mt-2 flex flex-wrap gap-2">
            {DONATION_TYPES.map((type) => (
              <label key={type} className="cursor-pointer">
                <input type="radio" value={type} className="peer sr-only" {...register('type')} />
                <span className="inline-flex min-h-11 items-center rounded-full border-2 border-gray-300 bg-white px-4 text-base font-medium text-ink peer-checked:border-ink peer-checked:bg-ink peer-checked:text-white peer-focus-visible:outline-2 peer-focus-visible:outline-offset-2 peer-focus-visible:outline-majorelle">
                  {t(`map.types.${type}`)}
                </span>
              </label>
            ))}
          </div>
        </fieldset>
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
        <div className="space-y-2">
          <label htmlFor="photo" className="block text-base font-medium">
            {t('donation.photo')}
          </label>
          <input
            id="photo"
            type="file"
            accept="image/jpeg,image/png,image/webp"
            capture="environment"
            aria-describedby="photo-hint"
            className="w-full text-base"
            onChange={onPhotoChange}
          />
          <p id="photo-hint" className="text-sm text-gray-600">
            {t('donation.photoHint')}
          </p>
          {photoError && (
            <p role="alert" className="text-sm text-red-600">
              {photoError}
            </p>
          )}
          {preview && (
            <div className="space-y-2">
              <img
                src={preview}
                alt={t('donation.photoPreview')}
                className="max-h-48 rounded-lg object-cover"
              />
              <button
                type="button"
                className="text-base text-gray-700 underline"
                onClick={() => {
                  setPhoto(null);
                  const input = document.getElementById('photo') as HTMLInputElement | null;
                  if (input) input.value = '';
                }}
              >
                {t('donation.photoRemove')}
              </button>
            </div>
          )}
        </div>
        <div className="space-y-3">
          <button
            type="button"
            aria-expanded={showOptions}
            aria-controls="donation-options"
            className="text-base font-medium text-brand underline"
            onClick={() => setShowOptions((open) => !open)}
          >
            {showOptions ? t('donation.hideOptions') : t('donation.showOptions')}
          </button>
          {showOptions && (
            <div id="donation-options">
              <DonationOptionsFields
                idPrefix="post"
                storage={storage}
                allergens={allergens}
                onStorageChange={setStorage}
                onAllergensChange={setAllergens}
                allowClearStorage
              />
            </div>
          )}
        </div>
        <div className="space-y-1">
          <label className="flex items-start gap-3 text-base">
            <input type="checkbox" className="mt-1 size-6" {...register('hygieneCertified')} />
            <span>{t('donation.hygiene')}</span>
          </label>
          {errors.hygieneCertified && (
            <p role="alert" className="text-sm text-red-600">
              {t(errors.hygieneCertified.message ?? '')}
            </p>
          )}
        </div>
        {serverError && (
          <p role="alert" className="text-base text-red-600">
            {serverError}
          </p>
        )}
        <Button type="submit" disabled={isSubmitting}>
          {t('donation.publish')}
        </Button>
      </form>
      <aside className="h-fit space-y-4 rounded-3xl bg-ink p-6 text-white">
        <StepPublish aria-hidden="true" className="h-24 w-24" />
        <p className="font-display text-xl font-bold">{t('donation.tipsTitle')}</p>
        <ul className="space-y-2 text-base text-white/90">
          {['tip1', 'tip2', 'tip3'].map((key) => (
            <li key={key} className="flex gap-2">
              <span aria-hidden="true" className="mt-2 h-2 w-2 shrink-0 rounded-full bg-marigold" />
              {t(`donation.${key}`)}
            </li>
          ))}
        </ul>
      </aside>
    </div>
  );
}
