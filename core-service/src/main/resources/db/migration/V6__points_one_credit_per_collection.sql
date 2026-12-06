-- US-25 (N3W-34) : filet de sécurité. Une collecte ne crédite chaque personne qu'une seule fois.
-- Les pénalités ne sont pas concernées : un même don peut être libéré puis re-réservé plusieurs fois.
CREATE UNIQUE INDEX uq_point_history_collection
    ON point_history (user_id, donation_id, reason)
    WHERE reason IN ('COLLECTED_DONOR', 'COLLECTED_ASSOCIATION');
