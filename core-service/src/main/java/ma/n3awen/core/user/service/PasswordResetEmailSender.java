package ma.n3awen.core.user.service;

import lombok.RequiredArgsConstructor;
import ma.n3awen.core.user.event.PasswordResetRequested;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/** Envoie le lien « mot de passe oublié » une fois la demande enregistrée en base. */
@Component
@RequiredArgsConstructor
public class PasswordResetEmailSender {

    private final MailDelivery delivery;

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void send(PasswordResetRequested event) {
        PasswordResetEmailContent content = PasswordResetEmailContent.of(event.locale(), event.name(), event.link());
        delivery.deliver(event.email(), content.subject(), content.text(), content.html());
    }
}
