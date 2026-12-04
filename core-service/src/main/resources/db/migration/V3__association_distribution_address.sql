-- US-03 : adresse du local de distribution, exigée dans le dossier de vérification (CDC 6.1)
ALTER TABLE association_profiles ADD COLUMN distribution_address VARCHAR(255);
