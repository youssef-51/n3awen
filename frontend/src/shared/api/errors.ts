import { isAxiosError } from 'axios';
import type { ErrorResponse } from './types';

/** Code d'erreur métier renvoyé par l'API (ex. EMAIL_ALREADY_USED), ou null. */
export function apiErrorCode(error: unknown): string | null {
  if (isAxiosError<ErrorResponse>(error)) {
    return error.response?.data?.code ?? null;
  }
  return null;
}

/** Détails complémentaires d'une erreur (ex. blockedUntil pour ASSOCIATION_BLOCKED), ou un objet vide. */
export function apiErrorDetails(error: unknown): Record<string, unknown> {
  if (isAxiosError<ErrorResponse>(error)) {
    return error.response?.data?.details ?? {};
  }
  return {};
}
