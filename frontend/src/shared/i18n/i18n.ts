import i18n from 'i18next';
import { initReactI18next } from 'react-i18next';
import fr from './fr.json';
import ar from './ar.json';

const saved = typeof localStorage !== 'undefined' ? safeGet('lang') : null;

i18n.use(initReactI18next).init({
  resources: { fr: { translation: fr }, ar: { translation: ar } },
  lng: saved ?? 'fr',
  fallbackLng: 'fr',
  interpolation: { escapeValue: false },
});

applyDirection(i18n.language);

/** Change la langue et le sens d'écriture (RTL pour l'arabe). */
export function setLanguage(lang: 'fr' | 'ar') {
  i18n.changeLanguage(lang);
  applyDirection(lang);
  try {
    localStorage.setItem('lang', lang);
  } catch {
    /* stockage indisponible */
  }
}

function applyDirection(lang: string) {
  document.documentElement.lang = lang;
  document.documentElement.dir = lang === 'ar' ? 'rtl' : 'ltr';
}

function safeGet(key: string): string | null {
  try {
    return localStorage.getItem(key);
  } catch {
    return null;
  }
}

export default i18n;
