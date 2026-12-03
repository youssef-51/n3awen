package ma.n3awen.core.user.model;

/** Statut du compte (colonne users.status), voir diagramme 08. */
public enum AccountStatus {
    PENDING,
    ACTIVE,
    REJECTED,
    SUSPENDED,
    BANNED,
    DELETED;

    /** Un compte PENDING (association en attente de validation) peut se connecter pour déposer son dossier. */
    public boolean canLogin() {
        return this == ACTIVE || this == PENDING;
    }
}
