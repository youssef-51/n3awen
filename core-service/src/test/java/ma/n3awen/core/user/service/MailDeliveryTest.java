package ma.n3awen.core.user.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;

/** Remise des emails : envoi normal, SMTP absent (logs), SMTP en panne (jamais d'exception). */
class MailDeliveryTest {

        private final JavaMailSender javaMailSender = mock(JavaMailSender.class);
    @SuppressWarnings("unchecked")
    private final ObjectProvider<JavaMailSender> provider = mock(ObjectProvider.class);

    @Test
    void envoie_un_email_au_destinataire_avec_le_lien() throws Exception {
        when(provider.getIfAvailable()).thenReturn(javaMailSender);
        when(javaMailSender.createMimeMessage()).thenReturn(new MimeMessage((Session) null));

        new MailDelivery(provider, "N3awen <no-reply@n3awen.ma>").deliver("karim@test.ma", "Confirmez votre adresse", "texte", "<p>html</p>");

        var captor = ArgumentCaptor.forClass(MimeMessage.class);
        verify(javaMailSender).send(captor.capture());
        MimeMessage sent = captor.getValue();
        assertThat(sent.getAllRecipients()[0].toString()).isEqualTo("karim@test.ma");
        assertThat(sent.getSubject()).isEqualTo("Confirmez votre adresse");
    }

    @Test
    void sans_serveur_smtp_rien_n_est_envoye_et_rien_ne_plante() {
        when(provider.getIfAvailable()).thenReturn(null);

        assertThatCode(() -> new MailDelivery(provider, "x@n3awen.ma").deliver("karim@test.ma", "Sujet", "texte", "<p>html</p>")).doesNotThrowAnyException();
        verify(javaMailSender, never()).send(any(MimeMessage.class));
    }

    @Test
    void un_serveur_smtp_en_panne_ne_fait_pas_echouer_l_inscription() throws Exception {
        when(provider.getIfAvailable()).thenReturn(javaMailSender);
        when(javaMailSender.createMimeMessage()).thenReturn(new MimeMessage((Session) null));
        doThrow(new MailSendException("connexion refusée")).when(javaMailSender).send(any(MimeMessage.class));

        assertThatCode(() -> new MailDelivery(provider, "x@n3awen.ma").deliver("karim@test.ma", "Sujet", "texte", "<p>html</p>")).doesNotThrowAnyException();
    }
}
