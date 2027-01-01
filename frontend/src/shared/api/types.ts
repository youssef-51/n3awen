import type { components } from './schema';

/** Types générés depuis docs/api/openapi.yaml (npm run api:types). */
export type Schemas = components['schemas'];
export type RegisterRequest = Schemas['RegisterRequest'];
export type LoginRequest = Schemas['LoginRequest'];
export type TokenResponse = Schemas['AccessTokenResponse'];
export type CreateDonationRequest = Schemas['CreateDonationRequest'];
export type DonationResponse = Schemas['DonationResponse'];
export type ErrorResponse = Schemas['ErrorResponse'];
export type UserType = Schemas['UserType'];
