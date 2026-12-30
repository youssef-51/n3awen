import { useEffect, useRef, useState } from 'react';
import { Link, useSearchParams } from 'react-router-dom';
import { useTranslation } from 'react-i18next';
import { confirmEmail } from '../../shared/api/auth';
import { AuthLayout } from './AuthLayout';

type State = 'loading' | 'done' | 'failed';

/** Page ouverte depuis le lien de l'email d'inscription : /confirm-email?token=... (US-01). */
export default function ConfirmEmailPage() {
  const { t } = useTranslation();
  const [params] = useSearchParams();
  const token = params.get('token');
  const [state, setState] = useState<State>(token ? 'loading' : 'failed');
  // Le jeton ne sert qu'une fois : sans ce garde-fou, le double rendu de React en développement
  // enverrait deux fois la confirmation et la seconde échouerait.
  const sent = useRef(false);

  useEffect(() => {
    if (!token || sent.current) return;
    sent.current = true;
    confirmEmail(token).then(
      () => setState('done'),
      () => setState('failed'),
    );
  }, [token]);

  return (
    <AuthLayout>
      <section className="space-y-4 text-center" aria-live="polite">
        {state === 'loading' && <p>{t('auth.confirmEmailLoading')}</p>}
        {state === 'done' && (
          <>
            <h1 className="text-3xl font-bold">{t('auth.confirmEmailDoneTitle')}</h1>
            <p>{t('auth.confirmEmailDoneBody')}</p>
            <Link to="/login" className="block text-brand underline">
              {t('auth.login')}
            </Link>
          </>
        )}
        {state === 'failed' && (
          <>
            <h1 className="text-3xl font-bold">{t('auth.confirmEmailFailedTitle')}</h1>
            <p>{t('auth.confirmEmailFailedBody')}</p>
            <Link to="/login" className="block text-brand underline">
              {t('auth.login')}
            </Link>
          </>
        )}
      </section>
    </AuthLayout>
  );
}
