package ma.n3awen.core.user.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class VerificationEmailContentTest {

    private static final String LINK = "https://n3awen.ma/confirm-email?token=abc_123-XYZ";

    @Test
    void le_francais_est_la_langue_par_defaut() {
        for (String locale : new String[] {"fr", "en", null}) {
            var content = VerificationEmailContent.of(locale, "Karim", LINK);

            assertThat(content.subject()).contains("Confirmez");
            assertThat(content.rtl()).isFalse();
            assertThat(content.text()).contains("Bonjour Karim").contains(LINK);
            assertThat(content.html()).contains("dir=\"ltr\"").contains("href=\"" + LINK + "\"");
        }
    }

    @Test
    void l_arabe_est_ecrit_de_droite_a_gauche() {
        var content = VerificationEmailContent.of("ar", "كريم", LINK);

        assertThat(content.rtl()).isTrue();
        assertThat(content.text()).contains("كريم").contains(LINK);
        assertThat(content.html()).contains("dir=\"rtl\"").contains("lang=\"ar\"");
    }

    @Test
    void le_nom_saisi_ne_peut_pas_injecter_du_html() {
        var content = VerificationEmailContent.of("fr", "<script>alert(1)</script>", LINK);

        assertThat(content.html()).doesNotContain("<script>").contains("&lt;script&gt;");
    }

    @Test
    void l_esperluette_du_lien_est_echappee_dans_le_html() {
        var content = VerificationEmailContent.of("fr", "Karim", "https://n3awen.ma/confirm-email?token=a&b=c");

        assertThat(content.html()).contains("token=a&amp;b=c");
        assertThat(content.text()).contains("token=a&b=c");
    }
}
