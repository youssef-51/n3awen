package ma.n3awen.core.moderation.model;

import java.util.Set;
import ma.n3awen.core.user.model.UserType;

/**
 * Motifs de signalement (US-28). Une association signale un don (périmé, trompeur...) ; un donateur signale, sur
 * un de ses dons, l'association qui ne s'est pas présentée ou une revente suspectée.
 */
public enum ReportReason {
    PRODUIT_PERIME(UserType.ASSOCIATION),
    INFORMATIONS_TROMPEUSES(UserType.ASSOCIATION),
    ASSOCIATION_ABSENTE(UserType.DONOR),
    REVENTE_SUSPECTEE(UserType.DONOR),
    AUTRE(UserType.ASSOCIATION, UserType.DONOR);

    private final Set<UserType> reporters;

    ReportReason(UserType... reporters) {
        this.reporters = Set.of(reporters);
    }

    public boolean allowedFor(UserType type) {
        return reporters.contains(type);
    }
}
