-- =====================================================================
-- N3awen — notification-service — schéma initial (voir CDC, section 12.2)
-- user_id et donation_id sont des références logiques vers core-service
-- (pas de clé étrangère : chaque service a son propre schéma).
-- =====================================================================

CREATE TABLE notifications (
    id           UUID PRIMARY KEY,
    user_id      UUID NOT NULL,
    type         VARCHAR(50) NOT NULL,
    title        VARCHAR(200) NOT NULL,
    message      TEXT NOT NULL,
    donation_id  UUID,
    read         BOOLEAN NOT NULL DEFAULT FALSE,
    created_at   TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_notifications_user ON notifications (user_id, read, created_at DESC);

-- Idempotence : un événement Kafka n'est traité qu'une fois
CREATE TABLE processed_events (
    event_id      UUID PRIMARY KEY,
    processed_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_processed_events_date ON processed_events (processed_at);
