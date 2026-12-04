import { useState } from 'react';
import { useForm } from 'react-hook-form';
import { zodResolver } from '@hookform/resolvers/zod';
import { z } from 'zod';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useTranslation } from 'react-i18next';
import { getVerification, submitVerification } from '../../shared/api/associations';
import { apiErrorCode } from '../../shared/api/errors';
import { Button } from '../../shared/ui/Button';
import { Field } from '../../shared/ui/Field';

const MAX_BYTES = 5 * 1024 * 1024;
const ACCEPTED = ['application/pdf', 'image/jpeg', 'image/png'];

const schema = z.object({
  legalName: z.string().min(1, 'errors.required'),
  registrationNumber: z.string().min(1, 'errors.required'),
  registrationDate: z
    .string()
    .min(1, 'errors.required')
    .refine((v) => new Date(v).getTime() <= Date.now(), 'errors.dateFuture'),
  managerName: z.string().min(1, 'errors.required'),
  managerPhone: z.string().min(1, 'errors.required'),
  distributionAddress: z.string().min(1, 'errors.required'),
  document: z.custom<FileList>().optional(),
});
type FormValues = z.infer<typeof schema>;

/** Dépôt du dossier de vérification et suivi de son état (US-03). */
export default function VerificationPage() {
  const { t } = useTranslation();
  const queryClient = useQueryClient();
  const [serverError, setServerError] = useState<string | null>(null);
  const [sent, setSent] = useState(false);
  const { data: state } = useQuery({ queryKey: ['verification'], queryFn: getVerification });

  const {
    register,
    handleSubmit,
    setError,
    formState: { errors },
  } = useForm<FormValues>({
    resolver: zodResolver(schema),
    values: state && {
      legalName: state.legalName ?? '',
      registrationNumber: state.registrationNumber ?? '',
      registrationDate: '',
      managerName: '',
      managerPhone: '',
      distributionAddress: '',
    },
  });

  const mutation = useMutation({
    mutationFn: submitVerification,
    onSuccess: () => {
      setSent(true);
      return queryClient.invalidateQueries({ queryKey: ['verification'] });
    },
    onError: (error) => {
      const code = apiErrorCode(error);
      setServerError(
        (code && t(`apiErrors.${code}`, { defaultValue: '' })) || t('apiErrors.UNKNOWN'),
      );
    },
  });

  function onSubmit(values: FormValues) {
    setServerError(null);
    setSent(false);
    const file = values.document?.[0];
    if (file && (file.size > MAX_BYTES || !ACCEPTED.includes(file.type))) {
      setError('document', { message: 'errors.file' });
      return;
    }
    if (!file && !state?.dossierSubmitted) {
      setError('document', { message: 'errors.file' });
      return;
    }
    const form = new FormData();
    (
      [
        'legalName',
        'registrationNumber',
        'registrationDate',
        'managerName',
        'managerPhone',
        'distributionAddress',
      ] as const
    ).forEach((key) => form.append(key, values[key]));
    if (file) form.append('document', file);
    mutation.mutate(form);
  }

  if (!state) return null;

  const canSubmit = state.status === 'PENDING' || state.status === 'MORE_INFO';
  const statusKey =
    state.status === 'PENDING' && !state.dossierSubmitted
      ? 'verification.statusPENDING_EMPTY'
      : `verification.status${state.status}`;

  return (
    <section className="mx-auto max-w-md space-y-4 p-6">
      <h1 className="text-2xl font-bold">{t('verification.title')}</h1>
      <p role="status" className="rounded-lg bg-gray-100 p-3 text-base">
        {t(statusKey)}
        {state.rejectionReason && (
          <span className="mt-1 block text-sm">
            {t('verification.reason', { reason: state.rejectionReason })}
          </span>
        )}
      </p>
      {sent && <p className="text-base text-brand-dark">{t('verification.sent')}</p>}

      {canSubmit && (
        <form onSubmit={handleSubmit(onSubmit)} className="space-y-4" noValidate>
          <Field
            label={t('verification.legalName')}
            error={errors.legalName && t(errors.legalName.message ?? '')}
            {...register('legalName')}
          />
          <Field
            label={t('verification.registrationNumber')}
            error={errors.registrationNumber && t(errors.registrationNumber.message ?? '')}
            {...register('registrationNumber')}
          />
          <Field
            label={t('verification.registrationDate')}
            type="date"
            error={errors.registrationDate && t(errors.registrationDate.message ?? '')}
            {...register('registrationDate')}
          />
          <Field
            label={t('verification.managerName')}
            error={errors.managerName && t(errors.managerName.message ?? '')}
            {...register('managerName')}
          />
          <Field
            label={t('verification.managerPhone')}
            type="tel"
            error={errors.managerPhone && t(errors.managerPhone.message ?? '')}
            {...register('managerPhone')}
          />
          <Field
            label={t('verification.distributionAddress')}
            error={errors.distributionAddress && t(errors.distributionAddress.message ?? '')}
            {...register('distributionAddress')}
          />
          <Field
            label={t('verification.document')}
            type="file"
            accept="application/pdf,image/jpeg,image/png"
            error={errors.document && t(errors.document.message ?? '')}
            {...register('document')}
          />
          {serverError && (
            <p role="alert" className="text-base text-red-600">
              {serverError}
            </p>
          )}
          <Button type="submit" disabled={mutation.isPending}>
            {t('verification.submit')}
          </Button>
        </form>
      )}
    </section>
  );
}
