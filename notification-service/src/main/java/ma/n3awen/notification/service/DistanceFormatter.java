package ma.n3awen.notification.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.Locale;

/** Distance lisible pour « Nouveau don à 800 m » : mètres arrondis à 10 m sous 1 km, sinon kilomètres avec une décimale. */
final class DistanceFormatter {

    private DistanceFormatter() {
    }

    static String format(int meters) {
        if (meters < 1000) {
            int rounded = Math.max(10, (int) (Math.round(meters / 10.0) * 10));
            if (rounded < 1000) {
                return rounded + " m";
            }
        }
        BigDecimal km = BigDecimal.valueOf(meters).divide(BigDecimal.valueOf(1000), 1, RoundingMode.HALF_UP);
        var format = new DecimalFormat("0.#", DecimalFormatSymbols.getInstance(Locale.FRANCE));
        return format.format(km) + " km";
    }
}
