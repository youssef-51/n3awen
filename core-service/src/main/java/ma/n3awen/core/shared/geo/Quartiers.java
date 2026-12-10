package ma.n3awen.core.shared.geo;

import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Quartiers de Marrakech proposés dans les listes déroulantes (inscription, profil). Source unique : le frontend les
 * lit sur GET /api/public/quartiers. Les cinq premiers sont les quartiers pilotes du CDC ; tous ont leur classement mensuel.
 */
public final class Quartiers {

    public static final List<String> ALL = List.of(
            "Guéliz", "Médina", "Daoudiate", "Massira", "Sidi Youssef Ben Ali",
            "Agdal", "Amerchich", "Annakhil", "Azzouzia", "Bab Doukkala", "Hivernage", "Issil", "Kasbah",
            "Mellah", "Mhamid", "Palmeraie", "Semlalia", "Sidi Ghanem", "Targa");

    /**
     * Le nom officiel d'un quartier à partir de ce que l'utilisateur a écrit, sans tenir compte de la casse, des
     * accents, des espaces en trop ni des tirets (« gueliz », « SIDI  YOUSSEF-BEN ALI »).
     */
    public static Optional<String> canonical(String input) {
        if (input == null) {
            return Optional.empty();
        }
        String wanted = key(input);
        return ALL.stream().filter(q -> key(q).equals(wanted)).findFirst();
    }

    private static String key(String value) {
        return Normalizer.normalize(value, Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")
                .toLowerCase(Locale.ROOT)
                .replaceAll("[\\s-]+", " ")
                .trim();
    }

    private Quartiers() {
    }
}
