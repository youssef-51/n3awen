-- =====================================================================
-- Données de démo, suite (profil "demo" uniquement) : qui sont les donateurs et un historique de dons collectés
-- sur les 7 derniers jours, pour que le tableau de bord, le classement et les badges ne soient jamais vides
-- (CDC : « le jury ne doit jamais voir un écran vide »). Dates relatives à now() : elles suivent le jour du chargement.
-- Points et kilos suivent les règles de N3awenProperties : 10 points/kg pour le donateur, 5 points/kg pour l'association.
-- =====================================================================

-- US-01 : qui est le donateur
UPDATE users SET donor_category = 'BOULANGERIE' WHERE id = '00000000-0000-0000-0000-000000000101';
UPDATE users SET donor_category = 'RESTAURANT'  WHERE id = '00000000-0000-0000-0000-000000000102';
UPDATE users SET donor_category = 'HOTEL'       WHERE id = '00000000-0000-0000-0000-000000000103';

-- Une ligne = un don déjà collecté (donateur, association, don, jours écoulés depuis le don)
CREATE TEMPORARY TABLE demo_history (
    id          UUID,
    donor_id    UUID,
    assoc_id    UUID,
    title       VARCHAR(150),
    type        VARCHAR(20),
    quantity    INTEGER,
    weight_kg   NUMERIC(6,2),
    days_ago    INTEGER
) ON COMMIT DROP;

INSERT INTO demo_history VALUES
('00000000-0000-0000-0000-000000002001', '00000000-0000-0000-0000-000000000101', '00000000-0000-0000-0000-000000000201', '30 baguettes du soir',           'PAIN',  30, 12.00, 7),
('00000000-0000-0000-0000-000000002002', '00000000-0000-0000-0000-000000000101', '00000000-0000-0000-0000-000000000203', 'Buffet de mariage : restes',   'PACK',  40, 64.00, 6),
('00000000-0000-0000-0000-000000002003', '00000000-0000-0000-0000-000000000102', '00000000-0000-0000-0000-000000000202', 'Couscous du vendredi',         'PLAT',  25, 10.00, 6),
('00000000-0000-0000-0000-000000002004', '00000000-0000-0000-0000-000000000101', '00000000-0000-0000-0000-000000000201', 'Pain du soir',                 'PAIN',  40, 16.00, 5),
('00000000-0000-0000-0000-000000002005', '00000000-0000-0000-0000-000000000103', '00000000-0000-0000-0000-000000000201', 'Buffet du petit-déjeuner',    'PACK',   3, 15.00, 4),
('00000000-0000-0000-0000-000000002006', '00000000-0000-0000-0000-000000000102', '00000000-0000-0000-0000-000000000203', 'Tajine de poulet',            'PLAT',  20,  8.00, 3),
('00000000-0000-0000-0000-000000002007', '00000000-0000-0000-0000-000000000101', '00000000-0000-0000-0000-000000000202', '20 pains',                    'PAIN',  20, 10.00, 2),
('00000000-0000-0000-0000-000000002008', '00000000-0000-0000-0000-000000000103', '00000000-0000-0000-0000-000000000202', 'Fruits de saison',            'FRUIT',  6, 12.00, 1),
('00000000-0000-0000-0000-000000002009', '00000000-0000-0000-0000-000000000102', '00000000-0000-0000-0000-000000000201', 'Soupe harira',                'PLAT',  30, 12.00, 1);

INSERT INTO donations (id, donor_id, title, type, quantity, weight_kg, storage, location, expire_at, status, created_at, updated_at)
SELECT h.id, h.donor_id, h.title, h.type, h.quantity, h.weight_kg, 'AMBIANT', u.location,
       now() - make_interval(days => h.days_ago) + interval '4 hours',
       'COLLECTED',
       now() - make_interval(days => h.days_ago) - interval '2 hours',
       now() - make_interval(days => h.days_ago) - interval '1 hour'
FROM demo_history h JOIN users u ON u.id = h.donor_id;

-- Chaque don a été réservé 10 minutes après sa publication et collecté 25 minutes plus tard
INSERT INTO reservations (id, donation_id, association_id, idempotency_key, status, pickup_code_hash,
                          reserved_at, expires_at, collected_at)
SELECT gen_random_uuid(), h.id, h.assoc_id, gen_random_uuid(), 'COLLECTED',
       '$2a$12$ElxARkWGcOeeNcyzm5R0gO1CLS27TMvJaWeEmGS3wkKU2ogLXQzbe',
       now() - make_interval(days => h.days_ago) - interval '110 minutes',
       now() - make_interval(days => h.days_ago) - interval '95 minutes',
       now() - make_interval(days => h.days_ago) - interval '85 minutes'
FROM demo_history h;

INSERT INTO point_history (id, user_id, points, reason, donation_id, created_at)
SELECT gen_random_uuid(), h.donor_id, (h.weight_kg * 10)::int, 'COLLECTED_DONOR', h.id,
       now() - make_interval(days => h.days_ago) - interval '85 minutes'
FROM demo_history h
UNION ALL
SELECT gen_random_uuid(), h.assoc_id, (h.weight_kg * 5)::int, 'COLLECTED_ASSOCIATION', h.id,
       now() - make_interval(days => h.days_ago) - interval '85 minutes'
FROM demo_history h;

-- Compteurs des comptes (points et kilos), calculés depuis l'historique ci-dessus
UPDATE users u SET points = t.points, total_kg = t.kg
FROM (
    SELECT user_id, sum(points) AS points, sum(kg) AS kg FROM (
        SELECT donor_id AS user_id, (weight_kg * 10)::int AS points, weight_kg AS kg FROM demo_history
        UNION ALL
        SELECT assoc_id, (weight_kg * 5)::int, weight_kg FROM demo_history
    ) x GROUP BY user_id
) t
WHERE u.id = t.user_id;

-- Badges déjà gagnés (Boulangerie Guéliz : 102 kg, Héros Anti-Gaspillage dès 100 kg)
INSERT INTO user_badges (user_id, badge_code, earned_at)
SELECT u.id, b.code, now() - interval '2 days'
FROM users u JOIN badges b ON b.threshold_kg <= u.total_kg
ON CONFLICT (user_id, badge_code) DO NOTHING;
