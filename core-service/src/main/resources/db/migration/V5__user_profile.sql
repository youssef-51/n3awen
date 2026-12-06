-- US-04 : photo de profil et consentement de géolocalisation du navigateur (loi 09-08).
-- photo_key : clé MinIO d'une photo envoyée par l'utilisateur lui-même (POST /api/users/me/photo).
-- geolocation_consent_at : date du consentement, NULL = pas de consentement. Consentement séparé des CGU.
ALTER TABLE users
    ADD COLUMN photo_key              VARCHAR(255),
    ADD COLUMN geolocation_consent_at TIMESTAMPTZ;
