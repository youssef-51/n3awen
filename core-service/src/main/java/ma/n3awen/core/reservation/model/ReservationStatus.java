package ma.n3awen.core.reservation.model;

/** Statut d'une réservation (colonne reservations.status), voir diagramme 07. */
public enum ReservationStatus {
    ACTIVE,
    COLLECTED,
    RELEASED,
    CANCELLED
}
