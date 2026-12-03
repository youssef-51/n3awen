import { useState } from 'react';
import { useForm } from 'react-hook-form';
import { zodResolver } from '@hookform/resolvers/zod';
import { z } from 'zod';
import { useTranslation } from 'react-i18next';
import { createDonation } from '../../shared/api/donations';
import { apiErrorCode } from '../../shared/api/errors';
import { Button } from '../../shared/ui/Button';
import { Field } from '../../shared/ui/Field';

/** « Poster un don » : 3 champs obligatoires + certification d'hygiène (US-07, CDC 14.4). */
const schema = z.object({
  title: z.string().min(1, 'errors.required').max(150),
  quantity: z.coerce.number().int().min(1, 'errors.quantity'),
  expireAt: z
    .string()
    .min(1, 'errors.required')
    .refine((v) => new Date(v).getTime() > Date.now(), 'errors.future'),
  hygieneCertified: z.literal(true, { message: 'errors.hygiene' }),
});
type FormInput = z.input<typeof schema>;
type FormValues = z.output<typeof schema>;

export default function PostDonationPage() {
  const { t } = useTranslation();
  const [published, setPublished] = useState(false);
  const [serverError, setServerError] = useState<string | null>(null);
  const {
    register,
    handleSubmit,
    reset,
    formState: { errors, isSubmitting },
  } = useForm<FormInput, unknown, FormValues>({ resolver: zodResolver(schema) });

  async function onSubmit(values: FormValues) {
    setServerError(null);
    try {
      await createDonation({
        title: values.title,
        quantity: values.quantity,
        expireAt: new Date(values.expireAt).toISOString(),
        hygieneCertified: true,
      });
      reset();
      setPublished(true);
    } catch (error) {
      const code = apiErrorCode(error);
      setServerError(
        (code && t(`apiErrors.${code}`, { defaultValue: '' })) || t('apiErrors.UNKNOWN'),
      );
    }
  }

  return (
    <form onSubmit={handleSubmit(onSubmit)} className="mx-auto max-w-md space-y-4 p-6" noValidate>
      <h1 className="text-2xl font-bold">{t('donation.postTitle')}</h1>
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
  );
}
