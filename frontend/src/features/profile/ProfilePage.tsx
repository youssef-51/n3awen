import { useEffect, useState } from 'react';
import type { ChangeEvent } from 'react';
import { useForm } from 'react-hook-form';
import { zodResolver } from '@hookform/resolvers/zod';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Navigate } from 'react-router-dom';
import { z } from 'zod';
import { useTranslation } from 'react-i18next';
import { apiErrorCode } from '../../shared/api/errors';
import {
  deleteAccount,
  getProfile,
  updateProfile,
  uploadProfilePhoto,
  type UpdateProfileRequest,
  type UserProfile,
} from '../../shared/api/profile';
import { useSession } from '../../shared/auth/session';
import { setLanguage } from '../../shared/i18n/i18n';
import { Button } from '../../shared/ui/Button';
import { Field } from '../../shared/ui/Field';
import { DonorCategorySelect, type DonorCategory } from '../../shared/ui/DonorCategorySelect';
import { QuartierSelect } from '../../shared/ui/QuartierSelect';
import { ChangePasswordSection } from './ChangePasswordSection';

const PHOTO_TYPES = ['image/jpeg', 'image/png', 'image/webp'];
const PHOTO_MAX_BYTES = 5 * 1024 * 1024;

const schema = z.object({
  name: z.string().trim().min(1, 'errors.required').max(150),
  phone: z
    .string()
    .trim()
    .regex(/^(\+?[0-9 ]{8,20})?$/, 'errors.phone'),
  quartier: z.string().trim().max(100),
  address: z.string().trim().max(255),
  locale: z.enum(['fr', 'ar']),
  geolocationConsent: z.boolean(),
  donorCategory: z.string(),
});
type FormValues = z.infer<typeof schema>;

function toForm(profile: UserProfile): FormValues {
  return {
    name: profile.name ?? '',
    phone: profile.phone ?? '',
    quartier: profile.quartier ?? '',
    address: profile.address ?? '',
    locale: profile.locale === 'ar' ? 'ar' : 'fr',
    geolocationConsent: profile.geolocationConsent ?? false,
    donorCategory: profile.donorCategory ?? '',
  };
}

function initials(name: string) {
  return name
    .split(/\s+/)
    .filter(Boolean)
    .slice(0, 2)
    .map((part) => part[0].toUpperCase())
    .join('');
}

/** « Mon profil » (US-04) : informations modifiables (pas l'email ni le type), photo, points, badges, langue, consentement. */
export default function ProfilePage() {
  const { t, i18n } = useTranslation();
  const role = useSession((s) => s.role);
  const queryClient = useQueryClient();
  const [notice, setNotice] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);

  const {
    data: profile,
    isLoading,
    isError,
  } = useQuery({ queryKey: ['profile'], queryFn: getProfile, enabled: Boolean(role) });

  const message = (e: unknown) => {
    const code = apiErrorCode(e);
    return (code && t(`apiErrors.${code}`, { defaultValue: '' })) || t('apiErrors.UNKNOWN');
  };
  const refresh = () => queryClient.invalidateQueries({ queryKey: ['profile'] });

  const save = useMutation({
    mutationFn: (body: UpdateProfileRequest) => updateProfile(body),
    onSuccess: (updated) => {
      setError(null);
      setNotice(t('profile.saved'));
      // La langue choisie s'applique tout de suite, avec le sens d'écriture.
      if (updated.locale === 'fr' || updated.locale === 'ar') setLanguage(updated.locale);
      void refresh();
    },
    onError: (e) => {
      setNotice(null);
      setError(message(e));
    },
  });

  const photo = useMutation({
    mutationFn: async (file: File) => {
      const { photoKey } = await uploadProfilePhoto(file);
      return updateProfile({ photoKey });
    },
    onSuccess: () => {
      setError(null);
      setNotice(t('profile.photoSaved'));
      void refresh();
    },
    onError: (e) => {
      setNotice(null);
      setError(message(e));
    },
  });

  const removePhoto = useMutation({
    mutationFn: () => updateProfile({ removePhoto: true }),
    onSuccess: () => {
      setError(null);
      setNotice(t('profile.photoRemoved'));
      void refresh();
    },
    onError: (e) => setError(message(e)),
  });

  function onPhotoChange(event: ChangeEvent<HTMLInputElement>) {
    const file = event.target.files?.[0];
    event.target.value = '';
    if (!file) return;
    if (!PHOTO_TYPES.includes(file.type)) {
      setNotice(null);
      setError(t('errors.photoType'));
    } else if (file.size > PHOTO_MAX_BYTES) {
      setNotice(null);
      setError(t('errors.photoSize'));
    } else {
      setError(null);
      photo.mutate(file);
    }
  }

  if (!role) return <Navigate to="/login" replace />;
  if (isLoading) return null;
  if (isError || !profile) {
    return (
      <p role="alert" className="p-6 text-center text-red-600">
        {t('profile.loadError')}
      </p>
    );
  }

  // Badges avec leur date d'obtention ; un serveur plus ancien ne renvoie que les codes.
  const earnedBadges: { code?: string; name?: string; earnedAt?: string }[] =
    profile.earnedBadges ?? (profile.badges ?? []).map((code) => ({ code }));

  return (
    <section className="mx-auto max-w-xl space-y-6 p-6">
      <h1 className="text-2xl font-bold">{t('profile.title')}</h1>

      <div className="flex items-center gap-4 rounded-3xl border border-gray-200 bg-white p-5 shadow-sm">
        {profile.photoUrl ? (
          <img
            src={profile.photoUrl}
            alt={t('profile.photoAlt')}
            className="h-20 w-20 rounded-full object-cover"
          />
        ) : (
          <div
            aria-hidden="true"
            className="flex h-20 w-20 items-center justify-center rounded-full bg-green-50 text-2xl font-bold text-brand-dark"
          >
            {initials(profile.name ?? '')}
          </div>
        )}
        <div className="space-y-2">
          <label htmlFor="profile-photo" className="block text-base font-medium">
            {t('profile.photoChange')}
          </label>
          <input
            id="profile-photo"
            type="file"
            accept="image/jpeg,image/png,image/webp"
            onChange={onPhotoChange}
            disabled={photo.isPending}
            className="w-full text-base"
          />
          {profile.photoUrl && (
            <button
              type="button"
              className="text-base text-gray-700 underline"
              onClick={() => removePhoto.mutate()}
              disabled={removePhoto.isPending}
            >
              {t('profile.photoRemove')}
            </button>
          )}
          <p className="text-sm text-gray-600">{t('donation.photoHint')}</p>
        </div>
      </div>

      <div className="grid grid-cols-2 gap-3">
        <div className="rounded-2xl border border-gray-200 bg-white p-4 shadow-sm">
          <p className="font-display text-4xl font-bold text-ink">{profile.points ?? 0}</p>
          <p className="text-base text-gray-700">{t('dashboard.points')}</p>
        </div>
        <div className="rounded-2xl border border-gray-200 bg-white p-4 shadow-sm">
          <p className="text-base font-semibold">{t('dashboard.badges')}</p>
          {earnedBadges.length === 0 ? (
            <p className="text-sm text-gray-600">{t('profile.noBadges')}</p>
          ) : (
            <ul className="mt-1 space-y-1">
              {earnedBadges.map((badge) => (
                <li
                  key={badge.code}
                  className="flex flex-wrap items-baseline justify-between gap-x-2 rounded-lg bg-green-50 px-2 py-1 text-sm text-brand-dark"
                >
                  <span className="font-medium">
                    {t(`dashboard.badge.${badge.code}`, { defaultValue: badge.name ?? badge.code })}
                  </span>
                  {badge.earnedAt && (
                    <span className="text-gray-600">
                      {t('profile.badgeEarned', {
                        date: new Intl.DateTimeFormat(i18n.language, {
                          dateStyle: 'medium',
                        }).format(new Date(badge.earnedAt)),
                      })}
                    </span>
                  )}
                </li>
              ))}
            </ul>
          )}
        </div>
      </div>

      <dl className="space-y-1 rounded-xl bg-gray-50 p-3 text-base">
        <div className="flex justify-between gap-3">
          <dt className="text-gray-600">{t('profile.email')}</dt>
          <dd>{profile.email}</dd>
        </div>
        <div className="flex justify-between gap-3">
          <dt className="text-gray-600">{t('profile.accountType')}</dt>
          <dd>{t(`profile.types.${profile.type}`)}</dd>
        </div>
        <p className="pt-1 text-sm text-gray-500">{t('profile.fixedHint')}</p>
      </dl>

      <ProfileForm
        profile={profile}
        saving={save.isPending}
        error={error}
        notice={notice}
        onSubmit={(values) => {
          setNotice(null);
          // Un champ vidé part en chaîne vide : le serveur l'efface.
          save.mutate({
            name: values.name,
            phone: values.phone,
            quartier: values.quartier,
            address: values.address,
            locale: values.locale,
            geolocationConsent: values.geolocationConsent,
            ...(profile.type === 'DONOR' &&
              values.donorCategory && { donorCategory: values.donorCategory as DonorCategory }),
          });
        }}
      />

      <ChangePasswordSection />
      {profile.type !== 'ADMIN' && <DeleteAccount message={message} />}
    </section>
  );
}

interface ProfileFormProps {
  profile: UserProfile;
  saving: boolean;
  error: string | null;
  notice: string | null;
  onSubmit: (values: FormValues) => void;
}

/**
 * Formulaire du profil. Ses valeurs de départ sont posées dès le premier rendu (defaultValues) : le champ quartier
 * attend sa liste et s'enregistre plus tard, ce qui ne doit pas vider les autres champs.
 */
function ProfileForm({ profile, saving, error, notice, onSubmit }: ProfileFormProps) {
  const { t } = useTranslation();
  const {
    register,
    handleSubmit,
    reset,
    formState: { errors },
  } = useForm<FormValues>({ resolver: zodResolver(schema), defaultValues: toForm(profile) });

  // Après un enregistrement, le profil est rechargé : le formulaire reprend les valeurs du serveur.
  useEffect(() => {
    reset(toForm(profile));
  }, [profile, reset]);

  return (
    <form className="space-y-4" noValidate onSubmit={handleSubmit(onSubmit)}>
      <Field
        label={t('profile.name')}
        error={errors.name && t(errors.name.message ?? '')}
        {...register('name')}
      />
      <Field
        label={t('profile.phone')}
        type="tel"
        inputMode="tel"
        error={errors.phone && t(errors.phone.message ?? '')}
        {...register('phone')}
      />
      {profile.type === 'DONOR' && (
        <DonorCategorySelect label={t('donorCategory.label')} {...register('donorCategory')} />
      )}
      <QuartierSelect
        label={t('profile.quartier')}
        current={profile.quartier}
        {...register('quartier')}
      />
      <Field label={t('profile.address')} {...register('address')} />

      <fieldset className="space-y-2">
        <legend className="text-base font-medium">{t('profile.language')}</legend>
        <label className="flex items-center gap-3 text-base">
          <input type="radio" value="fr" {...register('locale')} />
          Français
        </label>
        <label className="flex items-center gap-3 text-base">
          <input type="radio" value="ar" {...register('locale')} />
          العربية
        </label>
      </fieldset>

      <div className="space-y-1">
        <label className="flex items-start gap-3 text-base">
          <input type="checkbox" className="mt-1 h-5 w-5" {...register('geolocationConsent')} />
          <span>{t('profile.geoConsent')}</span>
        </label>
        <p className="text-sm text-gray-600">{t('profile.geoConsentHelp')}</p>
      </div>

      {error && (
        <p role="alert" className="text-base text-red-600">
          {error}
        </p>
      )}
      {notice && (
        <p role="status" className="text-base font-semibold text-green-800">
          {notice}
        </p>
      )}
      <Button type="submit" disabled={saving}>
        {saving ? t('profile.saving') : t('profile.save')}
      </Button>
    </form>
  );
}

/** « Supprimer mon compte » (US-06, loi 09-08) : action définitive, demandée en deux temps. */
function DeleteAccount({ message }: { message: (e: unknown) => string }) {
  const { t } = useTranslation();
  const signOut = useSession((s) => s.signOut);
  const queryClient = useQueryClient();
  const [confirming, setConfirming] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const remove = useMutation({
    mutationFn: deleteAccount,
    onSuccess: () => {
      queryClient.clear();
      signOut(); // plus de session : la page renvoie vers la connexion
    },
    onError: (e) => setError(message(e)),
  });

  return (
    <section
      aria-labelledby="delete-account"
      className="space-y-3 rounded-xl border border-red-200 p-4"
    >
      <h2 id="delete-account" className="text-lg font-semibold text-red-700">
        {t('profile.delete.title')}
      </h2>
      <p className="text-base text-gray-700">{t('profile.delete.help')}</p>
      {!confirming ? (
        <Button variant="outline" onClick={() => setConfirming(true)}>
          {t('profile.delete.start')}
        </Button>
      ) : (
        <div className="space-y-2">
          <p role="alert" className="text-base font-medium text-red-700">
            {t('profile.delete.warning')}
          </p>
          <div className="grid grid-cols-2 gap-2">
            <Button onClick={() => remove.mutate()} disabled={remove.isPending}>
              {t('profile.delete.confirm')}
            </Button>
            <Button variant="outline" onClick={() => setConfirming(false)}>
              {t('admin.cancel')}
            </Button>
          </div>
        </div>
      )}
      {error && (
        <p role="alert" className="text-base text-red-600">
          {error}
        </p>
      )}
    </section>
  );
}
