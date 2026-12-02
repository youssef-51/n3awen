-- Exécuté une seule fois, à la création du volume PostgreSQL.
-- Un schéma par service ; PostGIS reste dans public (déjà installé par l'image postgis).
CREATE EXTENSION IF NOT EXISTS postgis;
CREATE SCHEMA IF NOT EXISTS core;
CREATE SCHEMA IF NOT EXISTS notification;
