package ma.n3awen.core.user.service;

import lombok.RequiredArgsConstructor;
import ma.n3awen.core.user.event.EmailVerificationRequested;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/** Envoie l'email de confirmation d'adresse (US-01) une fois l'inscription validée en base, sans retarder la réponse HTTP. */
@Component
@RequiredArgsConstructor
public class VerificationEmailSender {

    private final MailDelivery delivery;

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void send(EmailVerificationRequested event) {
        VerificationEmailContent content = VerificationEmailContent.of(event.locale(), event.name(), event.link());
        delivery.deliver(event.email(), content.subject(), content.text(), content.html());
    }
}
