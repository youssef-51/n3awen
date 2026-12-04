package ma.n3awen.core.user.repository;

import java.util.UUID;
import ma.n3awen.core.user.model.VerificationStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import ma.n3awen.core.user.entity.AssociationProfile;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AssociationProfileRepository extends JpaRepository<AssociationProfile, UUID> {

    boolean existsByRegistrationNumber(String registrationNumber);

    boolean existsByRegistrationNumberAndUserIdNot(String registrationNumber, UUID userId);

    /** Dossiers réellement déposés (scan présent) dans un statut donné, pour l'écran admin. */
    Page<AssociationProfile> findByVerificationStatusAndDocumentKeyIsNotNull(VerificationStatus status, Pageable pageable);
}
