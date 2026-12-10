-- US-26 (N3W-35) : les badges sont attribués à chaque collecte. Les comptes qui avaient déjà dépassé un seuil
-- avant cette version reçoivent leurs badges ici (date d'obtention : celle de la migration, la vraie date
-- n'a pas été gardée). Sans effet sur un compte qui a déjà le badge.
INSERT INTO user_badges (user_id, badge_code, earned_at)
SELECT u.id, b.code, now()
FROM users u
JOIN badges b ON b.threshold_kg <= u.total_kg
ON CONFLICT (user_id, badge_code) DO NOTHING;
