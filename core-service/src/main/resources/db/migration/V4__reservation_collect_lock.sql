-- US-18 : 5 codes de collecte faux de suite bloquent la validation pendant 5 minutes.
-- failed_attempts existe déjà ; on ajoute seulement la fin du blocage.
ALTER TABLE reservations ADD COLUMN collect_locked_until TIMESTAMPTZ;
