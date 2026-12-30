import { useState } from 'react';
import { useForm } from 'react-hook-form';
import { zodResolver } from '@hookform/resolvers/zod';
import { z } from 'zod';
import { Link, useSearchParams } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import { resetPassword } from '../../shared/api/auth';
import { apiErrorCode } from '../../shared/api/errors';
import { Button } from '../../shared/ui/Button';
import { Field } from '../../shared/ui/Field';
import { AuthLayout } from './AuthLayout';

const schema = z
  .object({
    password: z.string().min(8, 'errors.password').max(72, 'errors.password'),
    confirm: z.string(),
  })
  .refine((values) => values.password === values.confirm, {
    path: ['confirm'],
    message: 'errors.passwordMismatch',
  });
type FormValues = z.infer<typeof schema>;

/** Page ouverte depuis le lien de l'email : /reset-password?token=... Le lien ne sert qu'une fois. */
export default function ResetPasswordPage() {
  const { t } = useTranslation();
  const [params] = useSearchParams();
  const token = params.get('token');
  const [done, setDone] = useState(false);
  const [serverError, setServerError] = useState<string | null>(null);
  const {
    register,
    handleSubmit,
    formState: { errors, isSubmitting },
  } = useForm<FormValues>({ resolver: zodResolver(schema) });

  async function onSubmit({ password }: FormValues) {
    if (!token) return;
    setServerError(null);
    try {
      await resetPassword(token, password);
      setDone(true);
    } catch (error) {
      const code = apiErrorCode(error);
      setServerError(
        (code === 'INVALID_TOKEN' && t('auth.resetInvalidBody')) ||
          (code && t(`apiErrors.${code}`, { defaultValue: '' })) ||
          t('apiErrors.UNKNOWN'),
      );
    }
  }

  if (!token) {
    return (
      <AuthLayout>
        <section className="space-y-4 text-center">
          <h1 className="text-3xl font-bold">{t('auth.resetInvalidTitle')}</h1>
          <p>{t('auth.resetInvalidBody')}</p>
          <Link to="/forgot-password" className="block text-brand underline">
            {t('auth.resetAskAgain')}
          </Link>
        </section>
      </AuthLayout>
    );
  }

  if (done) {
    return (
      <AuthLayout>
        <section className="space-y-4 text-center" aria-live="polite">
          <h1 className="text-3xl font-bold">{t('auth.resetDoneTitle')}</h1>
          <p>{t('auth.resetDoneBody')}</p>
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
        <h1 className="text-3xl font-bold">{t('auth.resetTitle')}</h1>
        <Field
          label={t('auth.newPassword')}
          type="password"
          autoComplete="new-password"
          error={errors.password && t(errors.password.message ?? '')}
          {...register('password')}
        />
        <Field
          label={t('auth.confirmPassword')}
          type="password"
          autoComplete="new-password"
          error={errors.confirm && t(errors.confirm.message ?? '')}
          {...register('confirm')}
        />
        {serverError && (
          <p role="alert" className="text-base text-red-600">
            {serverError}{' '}
            <Link to="/forgot-password" className="font-semibold underline">
              {t('auth.resetAskAgain')}
            </Link>
          </p>
        )}
        <Button type="submit" disabled={isSubmitting}>
          {t('auth.resetSubmit')}
        </Button>
      </form>
    </AuthLayout>
  );
}
