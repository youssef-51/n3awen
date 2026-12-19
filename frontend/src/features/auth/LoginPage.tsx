import { useState } from 'react';
import { useForm } from 'react-hook-form';
import { zodResolver } from '@hookform/resolvers/zod';
import { z } from 'zod';
import { Link, useNavigate } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import { login } from '../../shared/api/auth';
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
  const [serverError, setServerError] = useState<string | null>(null);
  const {
    register,
    handleSubmit,
    formState: { errors, isSubmitting },
  } = useForm<FormValues>({ resolver: zodResolver(schema) });

  async function onSubmit(values: FormValues) {
    setServerError(null);
    try {
      const tokens = await login(values);
      signIn(tokens);
      navigate(landingPath(tokens.role, tokens.status), { replace: true });
    } catch (error) {
      const code = apiErrorCode(error);
      setServerError(
        (code && t(`apiErrors.${code}`, { defaultValue: '' })) || t('apiErrors.UNKNOWN'),
      );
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
        {serverError && (
          <p role="alert" className="text-base text-red-600">
            {serverError}
          </p>
        )}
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
