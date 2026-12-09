package ma.n3awen.core.donation.service;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import lombok.RequiredArgsConstructor;
import ma.n3awen.core.donation.repository.DonationWideningRepository;
import ma.n3awen.core.donation.repository.DonationWideningRepository.Widened;
import ma.n3awen.core.matching.dto.Recipient;
import ma.n3awen.core.matching.service.MatchingService;
import ma.n3awen.core.shared.config.N3awenProperties;
import ma.n3awen.core.shared.event.DonationEvents.DonationWidened;
import ma.n3awen.core.shared.event.DonationEvents.RecipientDistance;
import ma.n3awen.core.shared.event.Topics;
import ma.n3awen.core.shared.outbox.OutboxService;
import ma.n3awen.core.user.model.GeoPoint;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * US-24 (N3W-50, CDC 6.5) : un don que personne n'a réservé au bout de {@code widenAfter} (10 min) voit son rayon
 * passer à {@code widenedRadiusKm} (10 km), une seule fois. Les associations situées entre l'ancien et le nouveau
 * rayon sont prévenues par l'événement donation.widened ; celles qui l'étaient déjà ne le sont pas de nouveau, et
 * il n'y a pas de diffusion publique. Le changement de rayon et l'événement sont écrits dans la même transaction.
 */
@Service
@RequiredArgsConstructor
public class DonationWideningService {

    /** Taille maximale d'un lot par passage ; s'il en reste, le passage suivant les prend. */
    static final int BATCH_SIZE = 200;

    private final DonationWideningRepository repository;
    private final MatchingService matching;
    private final OutboxService outbox;
    private final N3awenProperties props;
    private final Clock clock;

    /** @return le nombre de dons dont le rayon vient d'être élargi */
    @Transactional
    public int widenUnreservedDonations() {
        Instant now = clock.instant();
        int widenedKm = props.matching().widenedRadiusKm();
        Instant createdBefore = now.minus(props.matching().widenAfter());

        List<Widened> widened = repository.widenDue(now, createdBefore, widenedKm, BATCH_SIZE);
        for (Widened donation : widened) {
            // Déjà prévenues à la publication : celles à moins de l'ancien rayon (distance en mètres, ST_DWithin <=).
            double alreadyNotifiedMeters = donation.previousRadiusKm() * 1000.0;
            List<Recipient> added = matching.findRecipients(new GeoPoint(donation.lat(), donation.lng()), widenedKm)
                    .stream()
                    .filter(r -> r.distanceMeters() > alreadyNotifiedMeters)
                    .toList();
            outbox.publish(Topics.DONATION_WIDENED, donation.donationId(), new DonationWidened(
                    donation.donationId(), widenedKm,
                    added.stream().map(Recipient::associationId).toList(),
                    donation.title(), donation.type(), donation.weightKg(), donation.expireAt(),
                    donation.lat(), donation.lng(),
                    added.stream().map(r -> new RecipientDistance(r.associationId(), r.distanceMeters())).toList()));
        }
        return widened.size();
    }
}
