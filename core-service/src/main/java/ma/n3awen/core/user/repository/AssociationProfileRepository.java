package ma.n3awen.core.user.repository;

import java.util.UUID;
import ma.n3awen.core.user.entity.AssociationProfile;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AssociationProfileRepository extends JpaRepository<AssociationProfile, UUID> {

    boolean existsByRegistrationNumber(String registrationNumber);

    boolean existsByRegistrationNumberAndUserIdNot(String registrationNumber, UUID userId);
}
