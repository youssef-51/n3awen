package ma.n3awen.core.user.model;

/** Type de compte (colonne users.type). ADMIN n'est jamais créé par l'inscription publique. */
public enum UserType {
    DONOR,
    ASSOCIATION,
    ADMIN
}
