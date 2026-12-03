package ma.n3awen.core.donation.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import ma.n3awen.core.donation.model.DonationStatus;
import ma.n3awen.core.donation.model.DonationType;
import ma.n3awen.core.donation.model.StorageType;

/**
 * Don. Les colonnes "location" (geography) et "allergens" (tableau) ne sont pas mappées :
 * elles sont écrites par DonationRepository.insert et lues par PostGIS dans le module matching.
 * Les créations passent par la requête native ; l'entité sert à la lecture et aux mises à jour de statut.
 */
@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Table(name = "donations")
public class Donation {

    @Id
    private UUID id;

    @Column(name = "donor_id", nullable = false)
    private UUID donorId;

    @Column(nullable = false, length = 150)
    private String title;

    private String description;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private DonationType type;

    @Column(nullable = false)
    private int quantity;

    @Column(name = "weight_kg", nullable = false, precision = 6, scale = 2)
    private BigDecimal weightKg;

    @Enumerated(EnumType.STRING)
    @Column(length = 20)
    private StorageType storage;

    @Column(name = "photo_key", length = 255)
    private String photoKey;

    @Column(name = "expire_at", nullable = false)
    private Instant expireAt;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private DonationStatus status;

    @Column(name = "radius_km", nullable = false)
    private int radiusKm;

    /** Verrou optimiste. */
    @Version
    private int version;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;
}
