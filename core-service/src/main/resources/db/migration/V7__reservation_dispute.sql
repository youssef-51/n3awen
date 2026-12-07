-- US « j'étais sur place » (N3W-51, CDC 6.8) : réclamation de l'association après une non-collecte.
-- disputed_at existe déjà ; on ajoute l'état de la réclamation, son motif et sa décision.
ALTER TABLE reservations
    ADD COLUMN dispute_status      VARCHAR(20) CHECK (dispute_status IN ('PENDING', 'ACCEPTED', 'REJECTED')),
    ADD COLUMN dispute_reason      TEXT,
    ADD COLUMN dispute_resolved_at TIMESTAMPTZ,
    ADD COLUMN dispute_resolved_by VARCHAR(20) CHECK (dispute_resolved_by IN ('DONOR', 'ADMIN'));
CREATE INDEX idx_reservations_dispute_pending ON reservations (disputed_at) WHERE dispute_status = 'PENDING';

-- Une pénalité annulée n'est jamais supprimée : la ligne PENALTY_CANCELLED (+20) pointe vers elle.
-- Une pénalité ne peut être annulée qu'une fois.
ALTER TABLE point_history ADD COLUMN cancels_id UUID REFERENCES point_history (id);
CREATE UNIQUE INDEX uq_point_history_cancels ON point_history (cancels_id) WHERE cancels_id IS NOT NULL;
