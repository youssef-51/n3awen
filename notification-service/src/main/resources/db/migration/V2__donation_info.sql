-- N3W-31 : titre des dons, appris par les événements donation.created.
-- Les événements de cycle de vie (réservé, libéré, collecté...) ne portent que des identifiants ;
-- ce titre permet d'écrire « Votre don « Couscous » a été réservé » sans appeler core-service.
-- donation_id est une référence logique vers core-service (pas de clé étrangère).
CREATE TABLE donation_info (
    donation_id UUID PRIMARY KEY,
    title       TEXT NOT NULL,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_donation_info_date ON donation_info (created_at);
