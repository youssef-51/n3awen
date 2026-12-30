import { useState } from 'react';
import { useForm } from 'react-hook-form';
import { zodResolver } from '@hookform/resolvers/zod';
import { z } from 'zod';
import { Link } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import { forgotPassword } from '../../shared/api/auth';
import { apiErrorCode } from '../../shared/api/errors';
import { Button } from '../../shared/ui/Button';
import { Field } from '../../shared/ui/Field';
import { AuthLayout } from './AuthLayout';

const schema = z.object({ email: z.string().email('errors.email') });
type FormValues = z.infer<typeof schema>;

/** « Mot de passe oublié ? » : l'adresse saisie reçoit un lien valable 1 heure. */
export default function ForgotPasswordPage() {
  const { t } = useTranslation();
  const [sent, setSent] = useState(false);
  const [serverError, setServerError] = useState<string | null>(null);
  const {
    register,
    handleSubmit,
    formState: { errors, isSubmitting },
  } = useForm<FormValues>({ resolver: zodResolver(schema) });

  async function onSubmit({ email }: FormValues) {
    setServerError(null);
    try {
      await forgotPassword(email);
      setSent(true);
    } catch (error) {
      const code = apiErrorCode(error);
      setServerError(
        (code && t(`apiErrors.${code}`, { defaultValue: '' })) || t('apiErrors.UNKNOWN'),
      );
    }
  }

  if (sent) {
    return (
      <AuthLayout>
        <section className="space-y-4 text-center">
          <h1 className="text-3xl font-bold">{t('auth.forgotSentTitle')}</h1>
          <p>{t('auth.forgotSentBody')}</p>
          <Link to="/login" className="block text-brand underline">
            {t('auth.backToLogin')}
          </Link>
        </section>
      </AuthLayout>
    );
  }

  return (
    <AuthLayout>
      <form onSubmit={handleSubmit(onSubmit)} className="space-y-4" noValidate>
        <h1 className="text-3xl font-bold">{t('auth.forgotTitle')}</h1>
        <p className="text-base text-gray-700">{t('auth.forgotHelp')}</p>
        <Field
          label={t('auth.email')}
          type="email"
          autoComplete="email"
          error={errors.email && t(errors.email.message ?? '')}
          {...register('email')}
        />
        {serverError && (
          <p role="alert" className="text-base text-red-600">
            {serverError}
          </p>
        )}
        <Button type="submit" disabled={isSubmitting}>
          {t('auth.forgotSubmit')}
        </Button>
        <p className="text-center text-base">
          <Link to="/login" className="font-semibold text-brand underline">
            {t('auth.backToLogin')}
          </Link>
        </p>
      </form>
    </AuthLayout>
  );
}
