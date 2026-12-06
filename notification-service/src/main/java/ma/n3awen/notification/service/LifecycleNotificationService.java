package ma.n3awen.notification.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import ma.n3awen.notification.dto.DonationPin;
import ma.n3awen.notification.dto.NotificationPush;
import ma.n3awen.notification.entity.Notification;
import ma.n3awen.notification.event.DonationEvents.DonationCancelled;
import ma.n3awen.notification.event.DonationEvents.DonationCollected;
import ma.n3awen.notification.event.DonationEvents.DonationExpired;
import ma.n3awen.notification.event.DonationEvents.DonationReleased;
import ma.n3awen.notification.event.DonationEvents.DonationReserved;
import ma.n3awen.notification.event.EventEnvelope;
import ma.n3awen.notification.event.Topics;
import ma.n3awen.notification.repository.DonationInfoStore;
import ma.n3awen.notification.repository.NotificationRepository;
import ma.n3awen.notification.repository.ProcessedEventStore;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * US-22 (N3W-31) : chaque changement de statut d'un don prévient les parties concernées (CDC 5.4, diagramme 03).
 *
 * <ul>
 *   <li>donation.reserved : le donateur ;</li>
 *   <li>donation.released : le donateur et l'association ;</li>
 *   <li>donation.collected : le donateur et l'association (points gagnés) ;</li>
 *   <li>donation.expired : le donateur ;</li>
 *   <li>donation.cancelled : l'autre partie. Quand le don lui-même est annulé : l'association si une réservation
 *       était en cours. Quand seule la réservation est annulée (reservationId présent, N3W-23) : le donateur si
 *       l'association annule, l'association si le donateur annule ; le don redevient disponible.</li>
 * </ul>
 *
 * <p>Comme pour donation.created : une notification enregistrée par destinataire (connecté ou non), dans la même
 * transaction que la marque « événement traité » (idempotence) ; les messages WebSocket partent après le commit.
 * Le pin diffusé sur /topic/donations ne contient aucune donnée personnelle : seulement l'identifiant et le statut.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class LifecycleNotificationService {

    static final String RESERVED = "RESERVED";
    static final String AVAILABLE = "AVAILABLE";
    static final String COLLECTED = "COLLECTED";
    static final String EXPIRED = "EXPIRED";
    static final String CANCELLED = "CANCELLED";
    /** Type de la notification quand seule la réservation est annulée : le texte affiché n'est pas celui d'un don annulé. */
    static final String RESERVATION_CANCELLED = "reservation.cancelled";

    private final ProcessedEventStore processedEvents;
    private final DonationInfoStore donationInfo;
    private final NotificationRepository notifications;
    private final NotificationPusher pusher;
    private final Clock clock;

    /** Ce qu'un destinataire reçoit, avec les champs propres à l'événement (null quand ils ne s'appliquent pas). */
    private record Message(UUID userId, String title, String text, BigDecimal weightKg, Integer points,
                           Integer noShowCount, Instant expireAt) {

        static Message of(UUID userId, String title, String text) {
            return new Message(userId, title, text, null, null, null, null);
        }
    }

    @Transactional
    public void onReserved(EventEnvelope<DonationReserved> event) {
        DonationReserved d = data(event);
        String donation = donationLabel(d.donationId());
        long minutes = d.expiresAt() == null || event.occurredAt() == null ? 0
                : Math.max(1, (Duration.between(event.occurredAt(), d.expiresAt()).toSeconds() + 59) / 60);
        String delay = minutes == 0 ? "" : " : elle a " + minutes + " min pour venir le récupérer";
        deliver(event, Topics.DONATION_RESERVED, d.donationId(), RESERVED, List.of(new Message(
                d.donorId(), "Don réservé", capitalize(donation) + " a été réservé par une association" + delay + ".",
                null, null, null, d.expiresAt())));
    }

    @Transactional
    public void onReleased(EventEnvelope<DonationReleased> event) {
        DonationReleased d = data(event);
        String donation = donationLabel(d.donationId());
        deliver(event, Topics.DONATION_RELEASED, d.donationId(), AVAILABLE, List.of(
                Message.of(d.donorId(), "Réservation expirée",
                        "La réservation de " + donation + " a expiré sans collecte : le don est de nouveau disponible."),
                new Message(d.associationId(), "Réservation expirée",
                        "Votre réservation de " + donation + " a expiré sans collecte. Non-collectes récentes : "
                                + d.noShowCount() + ".", null, null, d.noShowCount(), null)));
    }

    @Transactional
    public void onCollected(EventEnvelope<DonationCollected> event) {
        DonationCollected d = data(event);
        String collected = "Collecte confirmée : " + donationLabel(d.donationId()) + ", "
                + weight(d.weightKg()) + " kg" + points(d.pointsDonor()) + ".";
        String collectedByAssociation = "Collecte confirmée : " + donationLabel(d.donationId()) + ", "
                + weight(d.weightKg()) + " kg" + points(d.pointsAssociation()) + ".";
        deliver(event, Topics.DONATION_COLLECTED, d.donationId(), COLLECTED, List.of(
                new Message(d.donorId(), "Collecte confirmée", collected, d.weightKg(),
                        positive(d.pointsDonor()), null, null),
                new Message(d.associationId(), "Collecte confirmée", collectedByAssociation, d.weightKg(),
                        positive(d.pointsAssociation()), null, null)));
    }

    @Transactional
    public void onExpired(EventEnvelope<DonationExpired> event) {
        DonationExpired d = data(event);
        deliver(event, Topics.DONATION_EXPIRED, d.donationId(), EXPIRED, List.of(
                Message.of(d.donorId(), "Don expiré",
                        capitalize(donationLabel(d.donationId())) + " a expiré sans être collecté.")));
    }

    @Transactional
    public void onCancelled(EventEnvelope<DonationCancelled> event) {
        DonationCancelled d = data(event);
        String donation = donationLabel(d.donationId());
        boolean reservationOnly = d.reservationId() != null;
        List<Message> messages = new ArrayList<>();
        String pinStatus;
        if ("DONOR".equals(d.cancelledBy())) {
            if (reservationOnly) {
                pinStatus = AVAILABLE;         // le donateur annule la réservation : le don revient sur la carte
                if (d.associationId() != null) {
                    messages.add(Message.of(d.associationId(), "Réservation annulée",
                            "Le donateur a annulé votre réservation de " + donation
                                    + " : le don est de nouveau disponible."));
                }
            } else {
                pinStatus = CANCELLED;
                if (d.associationId() != null) {   // réservation en cours : l'association doit le savoir
                    messages.add(Message.of(d.associationId(), "Don annulé",
                            "Le donateur a annulé " + donation + ". Votre réservation est annulée."));
                }
            }
        } else if ("ASSOCIATION".equals(d.cancelledBy())) {
            pinStatus = AVAILABLE;             // l'association renonce : le don revient sur la carte
            messages.add(Message.of(d.donorId(), "Réservation annulée",
                    "L'association a annulé sa réservation de " + donation + " : le don est de nouveau disponible."));
        } else {
            throw new IllegalArgumentException("cancelledBy inconnu : " + d.cancelledBy());
        }
        deliver(event, reservationOnly ? RESERVATION_CANCELLED : Topics.DONATION_CANCELLED, d.donationId(),
                pinStatus, messages);
    }

    private void deliver(EventEnvelope<?> event, String type, UUID donationId, String pinStatus,
                         List<Message> messages) {
        if (!processedEvents.markProcessed(event.eventId())) {
            log.debug("Événement {} déjà traité, ignoré", event.eventId());
            return;
        }
        Instant now = clock.instant();
        String title = donationInfo.titleOf(donationId).orElse(null);
        List<Notification> created = new ArrayList<>();
        List<NotificationPush> pushes = new ArrayList<>();
        for (Message message : messages) {
            var notification = new Notification(UUID.randomUUID(), message.userId(), type, message.title(),
                    message.text(), donationId, now);
            created.add(notification);
            pushes.add(new NotificationPush(notification.getId(), type, message.title(), message.text(), donationId,
                    title, null, null, null, message.expireAt(), message.weightKg(), null, now, message.points(),
                    message.noShowCount()));
        }
        notifications.saveAll(created);

        var pin = new DonationPin(donationId, pinStatus, null, null, null);
        AfterCommit.run(() -> {
            for (int i = 0; i < pushes.size(); i++) {
                try {
                    pusher.pushToUser(messages.get(i).userId(), pushes.get(i));
                } catch (RuntimeException e) {
                    // Déjà enregistrée : l'utilisateur la verra à sa prochaine connexion.
                    log.warn("Notification {} non poussée en direct : {}", pushes.get(i).id(), e.toString());
                }
            }
            try {
                pusher.broadcastDonation(pin);
            } catch (RuntimeException e) {
                log.warn("Statut du don {} non diffusé : {}", pin.donationId(), e.toString());
            }
        });
    }

    /** « votre don « Couscous » », ou « votre don » si ce service ne connaît pas le titre (don antérieur). */
    private String donationLabel(UUID donationId) {
        return donationInfo.titleOf(donationId).map(t -> "votre don « " + t + " »").orElse("votre don");
    }

    private static <T> T data(EventEnvelope<T> event) {
        if (event.data() == null) {
            throw new IllegalArgumentException("Événement " + event.eventId() + " sans données");
        }
        return event.data();
    }

    private static String capitalize(String text) {
        return text.substring(0, 1).toUpperCase() + text.substring(1);
    }

    private static String weight(BigDecimal kg) {
        return kg == null ? "?" : kg.stripTrailingZeros().toPlainString();
    }

    private static String points(int points) {
        return points > 0 ? " (+" + points + (points == 1 ? " point)" : " points)") : "";
    }

    private static Integer positive(int points) {
        return points > 0 ? points : null;
    }
}
