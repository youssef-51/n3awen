import { useState } from 'react';
import { useForm } from 'react-hook-form';
import { zodResolver } from '@hookform/resolvers/zod';
import { z } from 'zod';
import { Link, Navigate, useNavigate } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import { login, resendConfirmation } from '../../shared/api/auth';
import { getProfile } from '../../shared/api/profile';
import { setLanguage } from '../../shared/i18n/i18n';
import { apiErrorCode } from '../../shared/api/errors';
import { landingPath } from '../../shared/auth/landing';
import { useSession } from '../../shared/auth/session';
import { Button } from '../../shared/ui/Button';
import { Field } from '../../shared/ui/Field';
import { AuthLayout } from './AuthLayout';

const schema = z.object({
  email: z.string().email('errors.email'),
  password: z.string().min(1, 'errors.required'),
});
type FormValues = z.infer<typeof schema>;

export default function LoginPage() {
  const { t } = useTranslation();
  const navigate = useNavigate();
  const signIn = useSession((s) => s.signIn);
  const role = useSession((s) => s.role);
  const status = useSession((s) => s.status);
  const [serverError, setServerError] = useState<string | null>(null);
  // Compte non confirmé : on propose de renvoyer le lien (« idle » → « sending » → « sent »).
  const [unconfirmed, setUnconfirmed] = useState(false);
  const [resend, setResend] = useState<'idle' | 'sending' | 'sent'>('idle');
  const {
    register,
    getValues,
    handleSubmit,
    formState: { errors, isSubmitting },
  } = useForm<FormValues>({ resolver: zodResolver(schema) });

  // Déjà connecté (session rétablie par le cookie après un rechargement, ou renvoi depuis une page d'un autre rôle) :
  // pas de formulaire de connexion. Pendant l'envoi du formulaire, c'est onSubmit qui redirige, après la langue du profil.
  if (role && !isSubmitting) {
    return <Navigate to={landingPath(role, status)} replace />;
  }

  async function onSubmit(values: FormValues) {
    setServerError(null);
    setUnconfirmed(false);
    setResend('idle');
    try {
      const tokens = await login(values);
      signIn(tokens);
      await applyProfileLanguage();
      navigate(landingPath(tokens.role, tokens.status), { replace: true });
    } catch (error) {
      const code = apiErrorCode(error);
      setUnconfirmed(code === 'EMAIL_NOT_CONFIRMED');
      setServerError(
        (code && t(`apiErrors.${code}`, { defaultValue: '' })) || t('apiErrors.UNKNOWN'),
      );
    }
  }

  async function onResend() {
    setResend('sending');
    try {
      await resendConfirmation(getValues('email'));
      setResend('sent');
    } catch (error) {
      const code = apiErrorCode(error);
      setServerError(
        (code && t(`apiErrors.${code}`, { defaultValue: '' })) || t('apiErrors.UNKNOWN'),
      );
      setResend('idle');
    }
  }

  return (
    <AuthLayout>
      <form onSubmit={handleSubmit(onSubmit)} className="space-y-4" noValidate>
        <h1 className="text-3xl font-bold">{t('auth.login')}</h1>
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
          autoComplete="current-password"
          error={errors.password && t(errors.password.message ?? '')}
          {...register('password')}
        />
        <p className="text-end text-base">
          <Link to="/forgot-password" className="text-brand underline">
            {t('auth.forgotLink')}
          </Link>
        </p>
        {serverError && (
          <p role="alert" className="text-base text-red-600">
            {serverError}
          </p>
        )}
        {unconfirmed &&
          (resend === 'sent' ? (
            <p role="status" className="text-base text-brand-dark">
              {t('auth.resendSent')}
            </p>
          ) : (
            <Button
              type="button"
              variant="outline"
              disabled={resend === 'sending'}
              onClick={onResend}
            >
              {t('auth.resendConfirmation')}
            </Button>
          ))}
        <Button type="submit" disabled={isSubmitting}>
          {t('auth.login')}
        </Button>
        <p className="text-center text-base text-gray-700">
          {t('auth.noAccount')}{' '}
          <Link to="/register" className="font-semibold text-brand underline">
            {t('auth.register')}
          </Link>
        </p>
      </form>
    </AuthLayout>
  );
}

/**
 * La langue est mémorisée dans le profil (locale fr ou ar) : à la connexion, on la retrouve, quel que soit
 * l'appareil. Si le profil ne répond pas (association en attente, réseau), la langue du navigateur reste.
 */
async function applyProfileLanguage() {
  try {
    const profile = await getProfile();
    if (profile.locale === 'fr' || profile.locale === 'ar') setLanguage(profile.locale);
  } catch {
    /* on garde la langue actuelle */
  }
}
