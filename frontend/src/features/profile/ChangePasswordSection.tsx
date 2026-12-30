import { useState } from 'react';
import { useForm } from 'react-hook-form';
import { zodResolver } from '@hookform/resolvers/zod';
import { z } from 'zod';
import { useTranslation } from 'react-i18next';
import { changePassword } from '../../shared/api/auth';
import { apiErrorCode } from '../../shared/api/errors';
import { useSession } from '../../shared/auth/session';
import { Button } from '../../shared/ui/Button';
import { Field } from '../../shared/ui/Field';

const schema = z
  .object({
    current: z.string().min(1, 'errors.required'),
    password: z.string().min(8, 'errors.password').max(72, 'errors.password'),
    confirm: z.string(),
  })
  .refine((values) => values.password === values.confirm, {
    path: ['confirm'],
    message: 'errors.passwordMismatch',
  });
type FormValues = z.infer<typeof schema>;

/**
 * « Changer mon mot de passe » (profil). Les autres appareils sont déconnectés ; la réponse du serveur
 * est la nouvelle session de celui-ci, qui reste donc connecté.
 */
export function ChangePasswordSection() {
  const { t } = useTranslation();
  const signIn = useSession((s) => s.signIn);
  const [error, setError] = useState<string | null>(null);
  const [done, setDone] = useState(false);
  const {
    register,
    handleSubmit,
    reset,
    formState: { errors, isSubmitting },
  } = useForm<FormValues>({ resolver: zodResolver(schema) });

  async function onSubmit({ current, password }: FormValues) {
    setError(null);
    setDone(false);
    try {
      signIn(await changePassword(current, password));
      reset();
      setDone(true);
    } catch (e) {
      const code = apiErrorCode(e);
      setError((code && t(`apiErrors.${code}`, { defaultValue: '' })) || t('apiErrors.UNKNOWN'));
    }
  }

  return (
    <section
      aria-labelledby="change-password"
      className="space-y-3 rounded-xl border border-gray-200 p-4"
    >
      <h2 id="change-password" className="text-lg font-semibold">
        {t('profile.password.title')}
      </h2>
      <p className="text-base text-gray-700">{t('profile.password.help')}</p>
      <form className="space-y-3" noValidate onSubmit={handleSubmit(onSubmit)}>
        <Field
          label={t('profile.password.current')}
          type="password"
          autoComplete="current-password"
          error={errors.current && t(errors.current.message ?? '')}
          {...register('current')}
        />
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
        {error && (
          <p role="alert" className="text-base text-red-600">
            {error}
          </p>
        )}
        {done && (
          <p role="status" className="text-base font-semibold text-green-800">
            {t('profile.password.done')}
          </p>
        )}
        <Button type="submit" disabled={isSubmitting}>
          {t('profile.password.submit')}
        </Button>
      </form>
    </section>
  );
}
