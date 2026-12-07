package ma.n3awen.notification.event;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.util.UUID;

/** Contenus (champ data) des événements de la réclamation « j'étais sur place » (CDC 6.8). */
public final class ReservationEvents {

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ReservationDisputed(
            UUID reservationId,
            UUID donationId,
            String donationTitle,
            UUID donorId,
            UUID associationId,
            String associationName) {
    }

    /** outcome : ACCEPTED ou REJECTED. decidedBy : DONOR ou ADMIN. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record DisputeResolved(
            UUID reservationId,
            UUID donationId,
            String donationTitle,
            UUID donorId,
            UUID associationId,
            String outcome,
            String decidedBy,
            boolean penaltyCancelled) {
    }

    private ReservationEvents() {
    }
}
