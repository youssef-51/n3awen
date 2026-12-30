package ma.n3awen.core.user.service;

import jakarta.mail.internet.MimeMessage;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Component;

/**
 * Remise d'un email (texte + HTML) au serveur SMTP. Un échec est journalisé et ne remonte jamais : une inscription
 * ou une demande de nouveau mot de passe ne doit pas échouer parce que le courrier est indisponible.
 * Sans serveur SMTP configuré (SPRING_MAIL_HOST absent), le message est écrit dans les logs : usage local seulement.
 */
@Component
@Slf4j
public class MailDelivery {

    private final ObjectProvider<JavaMailSender> mailSender;
    private final String from;

    public MailDelivery(ObjectProvider<JavaMailSender> mailSender, @Value("${n3awen.mail-from}") String from) {
        this.mailSender = mailSender;
        this.from = from;
    }

    public void deliver(String to, String subject, String text, String html) {
        JavaMailSender sender = mailSender.getIfAvailable();
        if (sender == null) {
            log.warn("Aucun serveur SMTP configuré : email « {} » pour {} :\n{}", subject, to, text);
            return;
        }
        try {
            MimeMessage message = sender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");
            helper.setFrom(from);
            helper.setTo(to);
            helper.setSubject(subject);
            helper.setText(text, html);
            sender.send(message);
            log.info("Email « {} » envoyé à {}", subject, to);
        } catch (Exception e) {
            log.error("Échec de l'envoi de l'email « {} » à {}", subject, to, e);
        }
    }
}
