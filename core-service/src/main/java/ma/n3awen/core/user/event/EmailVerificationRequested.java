package ma.n3awen.core.user.event;

/**
 * Événement interne (jamais publié sur Kafka : le contrat des événements interdit email et jeton) : un compte vient
 * d'être créé et son email doit être confirmé. Traité après le commit de l'inscription.
 */
public record EmailVerificationRequested(String email, String name, String locale, String link) {
}
