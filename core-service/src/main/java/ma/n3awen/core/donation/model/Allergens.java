package ma.n3awen.core.donation.model;

import java.util.List;
import java.util.Locale;

/**
 * Liste des allergènes d'un don (US-09). Les codes sont libres (lettres, chiffres, soulignement : la validation du DTO
 * s'en charge) pour ne pas bloquer un allergène que l'application ne connaît pas encore ; les 14 allergènes à
 * déclaration obligatoire proposés par l'écran « Poster un don » sont dans {@link #COMMON}.
 */
public final class Allergens {

    /** Les 14 allergènes à déclaration obligatoire (règlement européen 1169/2011), tels que le frontend les envoie. */
    public static final List<String> COMMON = List.of("GLUTEN", "CRUSTACES", "OEUFS", "POISSON", "ARACHIDES",
            "SOJA", "LAIT", "FRUITS_A_COQUE", "CELERI", "MOUTARDE", "SESAME", "SULFITES", "LUPIN", "MOLLUSQUES");

    /** Majuscules et sans doublon, dans l'ordre reçu : « gluten » et « GLUTEN » ne font qu'un seul allergène. */
    public static List<String> normalize(List<String> codes) {
        if (codes == null) {
            return null;
        }
        return codes.stream().map(c -> c.toUpperCase(Locale.ROOT)).distinct().toList();
    }

    private Allergens() {
    }
}
