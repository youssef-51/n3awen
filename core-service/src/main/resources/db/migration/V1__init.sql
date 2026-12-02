-- =====================================================================
-- N3awen — core-service — schéma initial (voir CDC, section 12.1)
-- PostGIS est installé dans le schéma public (image postgis/postgis) :
-- les types géographiques sont donc préfixés par public.
-- =====================================================================

-- ---------- Comptes ----------
CREATE TABLE users (
    id              UUID PRIMARY KEY,
    type            VARCHAR(20)  NOT NULL CHECK (type IN ('DONOR', 'ASSOCIATION', 'ADMIN')),
    status          VARCHAR(20)  NOT NULL CHECK (status IN ('PENDING', 'ACTIVE', 'REJECTED', 'SUSPENDED', 'BANNED', 'DELETED')),
    name            VARCHAR(150) NOT NULL,
    email           VARCHAR(255) NOT NULL UNIQUE,
    email_verified  BOOLEAN      NOT NULL DEFAULT FALSE,
    phone           VARCHAR(30),
    password_hash   VARCHAR(100) NOT NULL,
    quartier        VARCHAR(100),
    address         VARCHAR(255),
    location        public.geography(Point, 4326) NOT NULL,
    points          INTEGER       NOT NULL DEFAULT 0,
    total_kg        NUMERIC(10,2) NOT NULL DEFAULT 0,
    blocked_until   TIMESTAMPTZ,
    locale          VARCHAR(5)    NOT NULL DEFAULT 'fr',
    created_at      TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at      TIMESTAMPTZ   NOT NULL DEFAULT now()
);
CREATE INDEX idx_users_location ON users USING GIST (location);
CREATE INDEX idx_users_type_status ON users (type, status);

CREATE TABLE association_profiles (
    user_id              UUID PRIMARY KEY REFERENCES users (id),
    legal_name           VARCHAR(200) NOT NULL,
    registration_number  VARCHAR(100) NOT NULL UNIQUE,
    registration_date    DATE,
    document_key         VARCHAR(255),
    manager_name         VARCHAR(150),
    manager_phone        VARCHAR(30),
    verification_status  VARCHAR(20) NOT NULL DEFAULT 'PENDING'
        CHECK (verification_status IN ('PENDING', 'MORE_INFO', 'APPROVED', 'REJECTED')),
    rejection_reason     TEXT,
    reviewed_by          UUID REFERENCES users (id),
    reviewed_at          TIMESTAMPTZ,
    created_at           TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE refresh_tokens (
    id          UUID PRIMARY KEY,
    user_id     UUID NOT NULL REFERENCES users (id),
    token_hash  VARCHAR(100) NOT NULL UNIQUE,
    expires_at  TIMESTAMPTZ NOT NULL,
    revoked     BOOLEAN NOT NULL DEFAULT FALSE,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_refresh_tokens_user ON refresh_tokens (user_id);

-- ---------- Dons ----------
CREATE TABLE donations (
    id           UUID PRIMARY KEY,
    donor_id     UUID NOT NULL REFERENCES users (id),
    title        VARCHAR(150) NOT NULL,
    description  TEXT,
    type         VARCHAR(20) NOT NULL CHECK (type IN ('PLAT', 'PAIN', 'FRUIT', 'PACK', 'AUTRE')),
    quantity     INTEGER NOT NULL CHECK (quantity > 0),
    weight_kg    NUMERIC(6,2) NOT NULL CHECK (weight_kg > 0),
    storage      VARCHAR(20) CHECK (storage IN ('CHAUD', 'FROID', 'AMBIANT')),
    allergens    VARCHAR(50)[],
    photo_key    VARCHAR(255),
    location     public.geography(Point, 4326) NOT NULL,
    expire_at    TIMESTAMPTZ NOT NULL,
    status       VARCHAR(20) NOT NULL DEFAULT 'AVAILABLE'
        CHECK (status IN ('AVAILABLE', 'RESERVED', 'COLLECTED', 'EXPIRED', 'CANCELLED', 'HIDDEN')),
    radius_km    INTEGER NOT NULL DEFAULT 5,
    version      INTEGER NOT NULL DEFAULT 0,
    created_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT chk_donation_expire CHECK (expire_at > created_at)
);
CREATE INDEX idx_donations_location ON donations USING GIST (location);
CREATE INDEX idx_donations_status_expire ON donations (status, expire_at);
CREATE INDEX idx_donations_donor ON donations (donor_id);

-- ---------- Réservations ----------
CREATE TABLE reservations (
    id                UUID PRIMARY KEY,
    donation_id       UUID NOT NULL REFERENCES donations (id),
    association_id    UUID NOT NULL REFERENCES users (id),
    idempotency_key   UUID NOT NULL UNIQUE,
    status            VARCHAR(20) NOT NULL DEFAULT 'ACTIVE'
        CHECK (status IN ('ACTIVE', 'COLLECTED', 'RELEASED', 'CANCELLED')),
    pickup_code_hash  VARCHAR(100) NOT NULL,
    failed_attempts   INTEGER NOT NULL DEFAULT 0,
    reserved_at       TIMESTAMPTZ NOT NULL,
    expires_at        TIMESTAMPTZ NOT NULL,
    collected_at      TIMESTAMPTZ,
    disputed_at       TIMESTAMPTZ,
    cancelled_by      VARCHAR(20)
);
-- Filet de sécurité : jamais deux réservations actives sur un même don
CREATE UNIQUE INDEX uq_reservation_active_donation ON reservations (donation_id) WHERE status = 'ACTIVE';
CREATE INDEX idx_reservations_status_expires ON reservations (status, expires_at);
CREATE INDEX idx_reservations_association ON reservations (association_id, status, expires_at);

-- ---------- Gamification ----------
CREATE TABLE point_history (
    id           UUID PRIMARY KEY,
    user_id      UUID NOT NULL REFERENCES users (id),
    points       INTEGER NOT NULL,
    reason       VARCHAR(30) NOT NULL
        CHECK (reason IN ('COLLECTED_DONOR', 'COLLECTED_ASSOCIATION', 'PENALTY', 'PENALTY_CANCELLED')),
    donation_id  UUID REFERENCES donations (id),
    created_at   TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_point_history_user_date ON point_history (user_id, created_at);
CREATE INDEX idx_point_history_date ON point_history (created_at);

CREATE TABLE badges (
    code          VARCHAR(50) PRIMARY KEY,
    name          VARCHAR(100) NOT NULL,
    threshold_kg  INTEGER NOT NULL
);

CREATE TABLE user_badges (
    user_id     UUID NOT NULL REFERENCES users (id),
    badge_code  VARCHAR(50) NOT NULL REFERENCES badges (code),
    earned_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (user_id, badge_code)
);

INSERT INTO badges (code, name, threshold_kg) VALUES
    ('HERO', 'Héros Anti-Gaspillage', 100),
    ('LEGEND', 'Légende', 500),
    ('AMBASSADOR', 'Ambassadeur N3awen', 1000);

-- ---------- Modération ----------
CREATE TABLE reports (
    id           UUID PRIMARY KEY,
    donation_id  UUID NOT NULL REFERENCES donations (id),
    reporter_id  UUID NOT NULL REFERENCES users (id),
    reason       VARCHAR(50) NOT NULL,
    comment      TEXT,
    status       VARCHAR(20) NOT NULL DEFAULT 'OPEN' CHECK (status IN ('OPEN', 'ACCEPTED', 'REJECTED')),
    created_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_report_once UNIQUE (donation_id, reporter_id)
);

CREATE TABLE admin_actions (
    id           UUID PRIMARY KEY,
    admin_id     UUID NOT NULL REFERENCES users (id),
    action       VARCHAR(50) NOT NULL,
    target_type  VARCHAR(30) NOT NULL,
    target_id    UUID NOT NULL,
    reason       TEXT,
    created_at   TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- ---------- Outbox (événements à publier sur Kafka) ----------
CREATE TABLE outbox_events (
    id            UUID PRIMARY KEY,
    aggregate_id  UUID NOT NULL,          -- clé Kafka (id du don ou de l'association)
    topic         VARCHAR(100) NOT NULL,
    payload       JSONB NOT NULL,
    created_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
    published_at  TIMESTAMPTZ
);
CREATE INDEX idx_outbox_unpublished ON outbox_events (created_at) WHERE published_at IS NULL;

-- ---------- ShedLock (tâches planifiées sur une seule instance) ----------
CREATE TABLE shedlock (
    name        VARCHAR(64)  NOT NULL PRIMARY KEY,
    lock_until  TIMESTAMPTZ  NOT NULL,
    locked_at   TIMESTAMPTZ  NOT NULL,
    locked_by   VARCHAR(255) NOT NULL
);
