import { setupServer } from 'msw/node';
import { handlers } from './handlers';

/** Utilisé par les tests Vitest. */
export const server = setupServer(...handlers);
