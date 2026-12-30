package ma.n3awen.core.user.event;

/** Événement interne (jamais publié sur Kafka : ni email ni jeton dans les événements) : un lien de réinitialisation du mot de passe doit être envoyé. */
public record PasswordResetRequested(String email, String name, String locale, String link) {
}
