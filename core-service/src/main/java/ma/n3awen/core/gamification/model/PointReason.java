package ma.n3awen.core.gamification.model;

/** Raisons possibles d'une ligne de point_history (même liste que la contrainte SQL). */
public enum PointReason {
    COLLECTED_DONOR,
    COLLECTED_ASSOCIATION,
    PENALTY,
    PENALTY_CANCELLED
}
