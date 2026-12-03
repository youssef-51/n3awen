import { isAxiosError } from 'axios';
import type { ErrorResponse } from './types';

/** Code d'erreur métier renvoyé par l'API (ex. EMAIL_ALREADY_USED), ou null. */
export function apiErrorCode(error: unknown): string | null {
  if (isAxiosError<ErrorResponse>(error)) {
    return error.response?.data?.code ?? null;
  }
  return null;
}
