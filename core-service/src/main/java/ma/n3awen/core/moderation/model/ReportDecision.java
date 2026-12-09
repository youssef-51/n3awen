package ma.n3awen.core.moderation.model;

/** Décision de l'admin sur un signalement en attente. */
public enum ReportDecision {
    ACCEPTED, REJECTED;

    public ReportStatus status() {
        return this == ACCEPTED ? ReportStatus.ACCEPTED : ReportStatus.REJECTED;
    }
}
