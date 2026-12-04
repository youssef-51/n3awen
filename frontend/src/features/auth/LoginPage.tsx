import { useState } from 'react';
import { useForm } from 'react-hook-form';
import { zodResolver } from '@hookform/resolvers/zod';
import { z } from 'zod';
import { useNavigate } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import { login } from '../../shared/api/auth';
import { apiErrorCode } from '../../shared/api/errors';
import { useSession } from '../../shared/auth/session';
import { Button } from '../../shared/ui/Button';
import { Field } from '../../shared/ui/Field';

const schema = z.object({
  email: z.string().email('errors.email'),
  password: z.string().min(1, 'errors.required'),
});
type FormValues = z.infer<typeof schema>;

const HOME_BY_ROLE = {
  DONOR: '/donations/new',
  ASSOCIATION: '/association/verification',
  ADMIN: '/admin/associations',
} as const;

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
      const home =
        tokens.role === 'ASSOCIATION' && tokens.status === 'ACTIVE'
          ? '/donations'
          : HOME_BY_ROLE[tokens.role ?? 'DONOR'];
      navigate(home, { replace: true });
    } catch (error) {
      const code = apiErrorCode(error);
      setServerError(
        (code && t(`apiErrors.${code}`, { defaultValue: '' })) || t('apiErrors.UNKNOWN'),
      );
    }
  }

  return (
    <form onSubmit={handleSubmit(onSubmit)} className="mx-auto max-w-md space-y-4 p-6" noValidate>
      <h1 className="text-2xl font-bold">{t('auth.login')}</h1>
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
    </form>
  );
}
