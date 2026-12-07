package ma.n3awen.core.shared.event;

import java.util.UUID;

/** Contenus (champ data) des événements liés à la réclamation « j'étais sur place » (CDC 6.8). */
public final class ReservationEvents {

    /** L'association dit être venue : le donateur doit confirmer ou refuser. */
    public record ReservationDisputed(
            UUID reservationId,
            UUID donationId,
            String donationTitle,
            UUID donorId,
            UUID associationId,
            String associationName) {
    }

    /**
     * Réclamation tranchée. outcome : ACCEPTED (réservation devenue COLLECTED) ou REJECTED (non-collecte maintenue).
     * decidedBy : DONOR ou ADMIN. penaltyCancelled : la pénalité de cette non-collecte a été annulée (+ points rendus).
     */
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
