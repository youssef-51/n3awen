package ma.n3awen.core.donation.dto;

import ma.n3awen.core.donation.model.DonationType;

/** Critères de recherche (US-10). type et urgent sont facultatifs ; sort : "distance" ou "expireAt". */
public record DonationSearchCriteria(
        double lat,
        double lng,
        int radiusKm,
        DonationType type,
        boolean urgent,
        String sort,
        int page,
        int size) {
}
