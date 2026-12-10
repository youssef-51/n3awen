package ma.n3awen.core.shared.event;

/** Noms des topics Kafka. Doit rester identique à docs/events/ et à la copie de notification-service. */
public final class Topics {

    public static final String DONATION_CREATED = "donation.created";
    public static final String DONATION_RESERVED = "donation.reserved";
    public static final String DONATION_RELEASED = "donation.released";
    public static final String DONATION_COLLECTED = "donation.collected";
    public static final String DONATION_EXPIRED = "donation.expired";
    public static final String DONATION_CANCELLED = "donation.cancelled";
    public static final String DONATION_WIDENED = "donation.widened";
    public static final String ASSOCIATION_VERIFIED = "association.verified";
    public static final String ASSOCIATION_BLOCKED = "association.blocked";
    public static final String ADMIN_ALERT = "admin.alert";
    public static final String RESERVATION_DISPUTED = "reservation.disputed";
    public static final String RESERVATION_DISPUTE_RESOLVED = "reservation.dispute_resolved";
    public static final String DONATION_MODERATED = "donation.moderated";
    public static final String REPORT_DECIDED = "report.decided";
    public static final String BADGE_EARNED = "badge.earned";

    private Topics() {
    }
}
