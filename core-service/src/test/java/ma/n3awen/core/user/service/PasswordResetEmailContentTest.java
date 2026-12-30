package ma.n3awen.core.user.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class PasswordResetEmailContentTest {

    private static final String LINK = "https://n3awen.ma/reset-password?token=abc_123-XYZ";

    @Test
    void le_francais_est_la_langue_par_defaut() {
        for (String locale : new String[] {"fr", "en", null}) {
            var content = PasswordResetEmailContent.of(locale, "Karim", LINK);

            assertThat(content.subject()).contains("Réinitialisez");
            assertThat(content.text()).contains("Bonjour Karim").contains(LINK).contains("1 heure");
            assertThat(content.html()).contains("dir=\"ltr\"").contains("href=\"" + LINK + "\"");
        }
    }

    @Test
    void l_arabe_est_ecrit_de_droite_a_gauche() {
        var content = PasswordResetEmailContent.of("ar", "كريم", LINK);

        assertThat(content.rtl()).isTrue();
        assertThat(content.text()).contains("كريم").contains(LINK);
        assertThat(content.html()).contains("dir=\"rtl\"");
    }

    @Test
    void le_nom_saisi_ne_peut_pas_injecter_du_html() {
        var content = PasswordResetEmailContent.of("fr", "<img src=x onerror=alert(1)>", LINK);

        assertThat(content.html()).doesNotContain("<img").contains("&lt;img");
    }
}
