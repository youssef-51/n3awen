package ma.n3awen.notification.kafka;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import ma.n3awen.notification.event.AdminEvents.AdminAlert;
import ma.n3awen.notification.event.AssociationEvents.AssociationBlocked;
import ma.n3awen.notification.event.EventEnvelope;
import ma.n3awen.notification.event.GamificationEvents.BadgeEarned;
import ma.n3awen.notification.event.ModerationEvents.DonationModerated;
import ma.n3awen.notification.event.ModerationEvents.ReportDecided;
import ma.n3awen.notification.event.ReservationEvents.DisputeResolved;
import ma.n3awen.notification.event.ReservationEvents.ReservationDisputed;
import ma.n3awen.notification.event.Topics;
import ma.n3awen.notification.service.AccountNotificationService;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JavaType;
import tools.jackson.databind.json.JsonMapper;

/**
 * Lit les événements de compte (blocage d'une association, alerte admin, réclamation « j'étais sur place », modération
 * des dons signalés) et les confie au service de notification.
 * Les erreurs suivent la politique de KafkaErrorConfig : 3 nouvelles tentatives puis topic .DLT.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class AccountEventsConsumer {

    static final int SUPPORTED_VERSION = 1;

    private final JsonMapper mapper;
    private final AccountNotificationService service;

    @KafkaListener(topics = Topics.ASSOCIATION_BLOCKED)
    public void onBlocked(String payload) {
        EventEnvelope<AssociationBlocked> event = read(payload, AssociationBlocked.class);
        if (supported(event)) {
            service.onBlocked(event);
        }
    }

    @KafkaListener(topics = Topics.ADMIN_ALERT)
    public void onAdminAlert(String payload) {
        EventEnvelope<AdminAlert> event = read(payload, AdminAlert.class);
        if (supported(event)) {
            service.onAdminAlert(event);
        }
    }

    @KafkaListener(topics = Topics.RESERVATION_DISPUTED)
    public void onDisputed(String payload) {
        EventEnvelope<ReservationDisputed> event = read(payload, ReservationDisputed.class);
        if (supported(event)) {
            service.onDisputed(event);
        }
    }

    @KafkaListener(topics = Topics.RESERVATION_DISPUTE_RESOLVED)
    public void onDisputeResolved(String payload) {
        EventEnvelope<DisputeResolved> event = read(payload, DisputeResolved.class);
        if (supported(event)) {
            service.onDisputeResolved(event);
        }
    }

    @KafkaListener(topics = Topics.DONATION_MODERATED)
    public void onDonationModerated(String payload) {
        EventEnvelope<DonationModerated> event = read(payload, DonationModerated.class);
        if (supported(event)) {
            service.onDonationModerated(event);
        }
    }

    @KafkaListener(topics = Topics.REPORT_DECIDED)
    public void onReportDecided(String payload) {
        EventEnvelope<ReportDecided> event = read(payload, ReportDecided.class);
        if (supported(event)) {
            service.onReportDecided(event);
        }
    }

    @KafkaListener(topics = Topics.BADGE_EARNED)
    public void onBadgeEarned(String payload) {
        EventEnvelope<BadgeEarned> event = read(payload, BadgeEarned.class);
        if (supported(event)) {
            service.onBadgeEarned(event);
        }
    }

    private <T> EventEnvelope<T> read(String payload, Class<T> dataType) {
        JavaType type = mapper.getTypeFactory().constructParametricType(EventEnvelope.class, dataType);
        return mapper.readValue(payload, type);
    }

    private static boolean supported(EventEnvelope<?> event) {
        if (event.version() != SUPPORTED_VERSION) {
            log.warn("{} en version {} non gérée, ignoré (eventId={})", event.type(), event.version(), event.eventId());
            return false;
        }
        return true;
    }
}
