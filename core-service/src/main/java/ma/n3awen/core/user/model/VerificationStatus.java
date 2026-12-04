package ma.n3awen.core.user.model;

/** Statut du dossier de vérification d'une association (diagramme 06). */
public enum VerificationStatus {
    PENDING,
    MORE_INFO,
    APPROVED,
    REJECTED;

    /** Le dossier ne peut être (re)déposé que s'il est en attente ou si un complément est demandé. */
    public boolean canSubmit() {
        return this == PENDING || this == MORE_INFO;
    }
}
