package ma.n3awen.core.user.service;

import jakarta.mail.internet.MimeMessage;
import lombok.extern.slf4j.Slf4j;
import ma.n3awen.core.user.event.EmailVerificationRequested;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Envoie l'email de confirmation d'adresse (US-01) une fois l'inscription validée en base, sans retarder la réponse
 * HTTP. Un échec d'envoi n'annule jamais l'inscription : il est journalisé (sans le lien, qui contient le jeton).
 * Sans serveur SMTP configuré (SPRING_MAIL_HOST absent), le lien est écrit dans les logs : usage local seulement.
 */
@Component
@Slf4j
public class VerificationEmailSender {

    private final ObjectProvider<JavaMailSender> mailSender;
    private final String from;

    public VerificationEmailSender(ObjectProvider<JavaMailSender> mailSender,
                                   @Value("${n3awen.mail-from}") String from) {
        this.mailSender = mailSender;
        this.from = from;
    }

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void send(EmailVerificationRequested event) {
        JavaMailSender sender = mailSender.getIfAvailable();
        if (sender == null) {
            log.warn("Aucun serveur SMTP configuré : lien de confirmation pour {} : {}", event.email(), event.link());
            return;
        }
        try {
            VerificationEmailContent content = VerificationEmailContent.of(event.locale(), event.name(), event.link());
            MimeMessage message = sender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");
            helper.setFrom(from);
            helper.setTo(event.email());
            helper.setSubject(content.subject());
            helper.setText(content.text(), content.html());
            sender.send(message);
            log.info("Email de confirmation envoyé à {}", event.email());
        } catch (Exception e) {
            log.error("Échec de l'envoi de l'email de confirmation à {}", event.email(), e);
        }
    }
}
