import { useState } from 'react';
import { useForm } from 'react-hook-form';
import { zodResolver } from '@hookform/resolvers/zod';
import { z } from 'zod';
import { Link } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import { register as registerAccount } from '../../shared/api/auth';
import { apiErrorCode } from '../../shared/api/errors';
import { Button } from '../../shared/ui/Button';
import { AuthLayout } from './AuthLayout';
import { Field } from '../../shared/ui/Field';
import {
  DONOR_CATEGORIES,
  DonorCategorySelect,
  type DonorCategory,
} from '../../shared/ui/DonorCategorySelect';
import { QuartierSelect } from '../../shared/ui/QuartierSelect';

/** Centre de Marrakech, utilisé tant que la position n'est pas choisie (la carte arrive avec N3W-19). */
const MARRAKECH = { latitude: 31.6295, longitude: -7.9811 };

const schema = z
  .object({
    type: z.enum(['DONOR', 'ASSOCIATION']),
    name: z.string().min(1, 'errors.required').max(150),
    email: z.string().email('errors.email'),
    password: z.string().min(8, 'errors.password').max(72, 'errors.password'),
    legalName: z.string().optional(),
    registrationNumber: z.string().optional(),
    quartier: z.string().optional(),
    donorCategory: z.string().optional(),
  })
  .refine((v) => v.type !== 'DONOR' || DONOR_CATEGORIES.some((c) => c === v.donorCategory), {
    path: ['donorCategory'],
    message: 'errors.required',
  })
  .refine((v) => v.type !== 'ASSOCIATION' || !!v.legalName?.trim(), {
    path: ['legalName'],
    message: 'errors.required',
  })
  .refine((v) => v.type !== 'ASSOCIATION' || !!v.registrationNumber?.trim(), {
    path: ['registrationNumber'],
    message: 'errors.required',
  });
type FormValues = z.infer<typeof schema>;

export default function RegisterPage() {
  const { t, i18n } = useTranslation();
  const [done, setDone] = useState(false);
  const [serverError, setServerError] = useState<string | null>(null);
  const {
    register,
    handleSubmit,
    watch,
    formState: { errors, isSubmitting },
  } = useForm<FormValues>({ resolver: zodResolver(schema), defaultValues: { type: 'DONOR' } });
  const isAssociation = watch('type') === 'ASSOCIATION';

  async function onSubmit(values: FormValues) {
    setServerError(null);
    try {
      const { donorCategory, ...account } = values;
      await registerAccount({
        ...account,
        ...(!isAssociation && { donorCategory: donorCategory as DonorCategory }),
        ...MARRAKECH,
        locale: i18n.language === 'ar' ? 'ar' : 'fr',
      });
      setDone(true);
    } catch (error) {
      const code = apiErrorCode(error);
      setServerError(
        (code && t(`apiErrors.${code}`, { defaultValue: '' })) || t('apiErrors.UNKNOWN'),
      );
    }
  }

  if (done) {
    return (
      <AuthLayout>
        <section className="space-y-4 text-center">
          <h1 className="text-3xl font-bold">{t('auth.checkEmailTitle')}</h1>
          <p>{t('auth.checkEmailBody')}</p>
          <Link to="/login" className="block text-brand underline">
            {t('auth.login')}
          </Link>
        </section>
      </AuthLayout>
    );
  }

  return (
    <AuthLayout>
      <form onSubmit={handleSubmit(onSubmit)} className="space-y-4" noValidate>
        <h1 className="text-3xl font-bold">{t('auth.register')}</h1>
        <div className="space-y-1">
          <label htmlFor="type" className="block text-base font-medium">
            {t('auth.accountType')}
          </label>
          <select
            id="type"
            className="min-h-12 w-full rounded-lg border border-gray-300 px-3 text-base"
            {...register('type')}
          >
            <option value="DONOR">{t('auth.donor')}</option>
            <option value="ASSOCIATION">{t('auth.association')}</option>
          </select>
        </div>
        {!isAssociation && (
          <DonorCategorySelect
            label={t('donorCategory.label')}
            error={errors.donorCategory && t(errors.donorCategory.message ?? '')}
            {...register('donorCategory')}
          />
        )}
        <Field
          label={t('auth.name')}
          autoComplete="name"
          error={errors.name && t(errors.name.message ?? '')}
          {...register('name')}
        />
        <Field
          label={t('auth.email')}
          type="email"
          autoComplete="email"
          error={errors.email && t(errors.email.message ?? '')}
          {...register('email')}
        />
        <Field
          label={t('auth.password')}
          type="password"
          autoComplete="new-password"
          error={errors.password && t(errors.password.message ?? '')}
          {...register('password')}
        />
        <QuartierSelect label={t('profile.quartier')} {...register('quartier')} />
        {isAssociation && (
          <>
            <Field
              label={t('auth.legalName')}
              error={errors.legalName && t(errors.legalName.message ?? '')}
              {...register('legalName')}
            />
            <Field
              label={t('auth.registrationNumber')}
              error={errors.registrationNumber && t(errors.registrationNumber.message ?? '')}
              {...register('registrationNumber')}
            />
          </>
        )}
        {serverError && (
          <p role="alert" className="text-base text-red-600">
            {serverError}
          </p>
        )}
        <Button type="submit" disabled={isSubmitting}>
          {t('auth.register')}
        </Button>
        <p className="text-center text-base text-gray-700">
          {t('auth.haveAccount')}{' '}
          <Link to="/login" className="font-semibold text-brand underline">
            {t('auth.login')}
          </Link>
        </p>
      </form>
    </AuthLayout>
  );
}
