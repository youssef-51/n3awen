-- N3W-74 (US-01) : catégorie du donateur (restaurant, boulangerie, hôtel...), choisie à l'inscription.
-- Nullable : les donateurs inscrits avant cette migration n'en ont pas encore, et les autres types de compte non plus.
ALTER TABLE users
    ADD COLUMN donor_category VARCHAR(20)
        CHECK (donor_category IN ('RESTAURANT', 'BOULANGERIE', 'TRAITEUR', 'SUPERMARCHE', 'HOTEL', 'AUTRE')),
    ADD CONSTRAINT users_donor_category_only_donor CHECK (donor_category IS NULL OR type = 'DONOR');
