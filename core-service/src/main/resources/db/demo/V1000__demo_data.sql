-- =====================================================================
-- Données de démo (profil "demo" uniquement) — Marrakech
-- Mot de passe de TOUS les comptes : Demo1234!
-- Les dons expirent 12 h après le premier démarrage : recréez la base
-- (make clean && make demo) avant chaque répétition de soutenance.
-- =====================================================================

-- Fonctions PostGIS préfixées par public. (schéma d'installation de PostGIS)
INSERT INTO users (id, type, status, name, email, email_verified, phone, password_hash, quartier, address, location) VALUES
('00000000-0000-0000-0000-000000000001', 'ADMIN', 'ACTIVE', 'Admin N3awen', 'admin@n3awen.ma', TRUE, '+212600000001',
 '$2a$12$ElxARkWGcOeeNcyzm5R0gO1CLS27TMvJaWeEmGS3wkKU2ogLXQzbe', 'Guéliz', 'Bureau N3awen',
 public.ST_SetSRID(public.ST_MakePoint(-8.0100, 31.6340), 4326)::public.geography),

-- Donateurs
('00000000-0000-0000-0000-000000000101', 'DONOR', 'ACTIVE', 'Boulangerie Guéliz', 'boulangerie@demo.ma', TRUE, '+212600000101',
 '$2a$12$ElxARkWGcOeeNcyzm5R0gO1CLS27TMvJaWeEmGS3wkKU2ogLXQzbe', 'Guéliz', 'Avenue Mohammed V',
 public.ST_SetSRID(public.ST_MakePoint(-8.0095, 31.6345), 4326)::public.geography),
('00000000-0000-0000-0000-000000000102', 'DONOR', 'ACTIVE', 'Restaurant Médina', 'restaurant@demo.ma', TRUE, '+212600000102',
 '$2a$12$ElxARkWGcOeeNcyzm5R0gO1CLS27TMvJaWeEmGS3wkKU2ogLXQzbe', 'Médina', 'Près de Jemaa el-Fna',
 public.ST_SetSRID(public.ST_MakePoint(-7.9891, 31.6258), 4326)::public.geography),
('00000000-0000-0000-0000-000000000103', 'DONOR', 'ACTIVE', 'Hôtel Hivernage', 'hotel@demo.ma', TRUE, '+212600000103',
 '$2a$12$ElxARkWGcOeeNcyzm5R0gO1CLS27TMvJaWeEmGS3wkKU2ogLXQzbe', 'Hivernage', 'Quartier Hivernage',
 public.ST_SetSRID(public.ST_MakePoint(-8.0150, 31.6230), 4326)::public.geography),

-- Associations vérifiées
('00000000-0000-0000-0000-000000000201', 'ASSOCIATION', 'ACTIVE', 'Association Amal', 'amal@demo.ma', TRUE, '+212600000201',
 '$2a$12$ElxARkWGcOeeNcyzm5R0gO1CLS27TMvJaWeEmGS3wkKU2ogLXQzbe', 'Daoudiate', 'Daoudiate',
 public.ST_SetSRID(public.ST_MakePoint(-8.0030, 31.6520), 4326)::public.geography),
('00000000-0000-0000-0000-000000000202', 'ASSOCIATION', 'ACTIVE', 'Association Tadamoun', 'tadamoun@demo.ma', TRUE, '+212600000202',
 '$2a$12$ElxARkWGcOeeNcyzm5R0gO1CLS27TMvJaWeEmGS3wkKU2ogLXQzbe', 'Sidi Youssef Ben Ali', 'Sidi Youssef Ben Ali',
 public.ST_SetSRID(public.ST_MakePoint(-7.9700, 31.6080), 4326)::public.geography),
('00000000-0000-0000-0000-000000000203', 'ASSOCIATION', 'ACTIVE', 'Association Al Khayr', 'alkhayr@demo.ma', TRUE, '+212600000203',
 '$2a$12$ElxARkWGcOeeNcyzm5R0gO1CLS27TMvJaWeEmGS3wkKU2ogLXQzbe', 'Massira', 'Massira',
 public.ST_SetSRID(public.ST_MakePoint(-8.0480, 31.6070), 4326)::public.geography),

-- Association en attente de vérification (pour montrer le back-office admin)
('00000000-0000-0000-0000-000000000204', 'ASSOCIATION', 'PENDING', 'Association Nour', 'nour@demo.ma', TRUE, '+212600000204',
 '$2a$12$ElxARkWGcOeeNcyzm5R0gO1CLS27TMvJaWeEmGS3wkKU2ogLXQzbe', 'Guéliz', 'Guéliz',
 public.ST_SetSRID(public.ST_MakePoint(-8.0120, 31.6360), 4326)::public.geography);

INSERT INTO association_profiles (user_id, legal_name, registration_number, registration_date, manager_name, manager_phone, verification_status, reviewed_by, reviewed_at) VALUES
('00000000-0000-0000-0000-000000000201', 'Association Amal pour la solidarité', 'MRK-2019-0412', '2019-04-12', 'Salma B.', '+212600000201', 'APPROVED', '00000000-0000-0000-0000-000000000001', now()),
('00000000-0000-0000-0000-000000000202', 'Association Tadamoun', 'MRK-2017-0088', '2017-02-03', 'Youssef A.', '+212600000202', 'APPROVED', '00000000-0000-0000-0000-000000000001', now()),
('00000000-0000-0000-0000-000000000203', 'Association Al Khayr', 'MRK-2021-0730', '2021-07-30', 'Fatima Z.', '+212600000203', 'APPROVED', '00000000-0000-0000-0000-000000000001', now()),
('00000000-0000-0000-0000-000000000204', 'Association Nour', 'MRK-2024-1105', '2024-11-05', 'Karim E.', '+212600000204', 'PENDING', NULL, NULL);

-- Quelques dons disponibles
INSERT INTO donations (id, donor_id, title, description, type, quantity, weight_kg, storage, location, expire_at) VALUES
('00000000-0000-0000-0000-000000001001', '00000000-0000-0000-0000-000000000102', '15 portions de tajine', 'Préparé ce midi', 'PLAT', 15, 6.00, 'CHAUD',
 public.ST_SetSRID(public.ST_MakePoint(-7.9891, 31.6258), 4326)::public.geography, now() + interval '12 hours'),
('00000000-0000-0000-0000-000000001002', '00000000-0000-0000-0000-000000000103', 'Viennoiseries du petit-déjeuner', 'Croissants et msemen', 'PAIN', 30, 3.00, 'AMBIANT',
 public.ST_SetSRID(public.ST_MakePoint(-8.0150, 31.6230), 4326)::public.geography, now() + interval '12 hours'),
('00000000-0000-0000-0000-000000001003', '00000000-0000-0000-0000-000000000103', 'Corbeilles de fruits', 'Oranges et bananes', 'FRUIT', 5, 8.00, 'AMBIANT',
 public.ST_SetSRID(public.ST_MakePoint(-8.0150, 31.6230), 4326)::public.geography, now() + interval '12 hours');
