package ma.n3awen.core.donation.service;

import java.time.Clock;
import java.util.List;
import lombok.RequiredArgsConstructor;
import ma.n3awen.core.donation.repository.DonationExpirationRepository;
import ma.n3awen.core.donation.repository.DonationExpirationRepository.Expired;
import ma.n3awen.core.shared.event.DonationEvents.DonationExpired;
import ma.n3awen.core.shared.event.Topics;
import ma.n3awen.core.shared.outbox.OutboxService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * US-13 (N3W-21) : expiration automatique des dons.
 * Le changement de statut et l'événement donation.expired sont écrits dans la même transaction (outbox).
 */
@Service
@RequiredArgsConstructor
public class DonationExpirationService {

    /** Taille maximale d'un lot par passage ; s'il en reste, le passage suivant les prend. */
    static final int BATCH_SIZE = 500;

    private final DonationExpirationRepository repository;
    private final OutboxService outbox;
    private final Clock clock;

    /** @return le nombre de dons passés en EXPIRED */
    @Transactional
    public int expireOverdueDonations() {
        List<Expired> expired = repository.expireOverdue(clock.instant(), BATCH_SIZE);
        for (Expired donation : expired) {
            outbox.publish(Topics.DONATION_EXPIRED, donation.donationId(),
                    new DonationExpired(donation.donationId(), donation.donorId()));
        }
        return expired.size();
    }
}
