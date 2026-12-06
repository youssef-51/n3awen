package ma.n3awen.core.donation.controller;

import jakarta.validation.Valid;
import java.util.UUID;
import ma.n3awen.core.donation.dto.DonationDetailResponse;
import ma.n3awen.core.donation.service.DonationDetailService;
import ma.n3awen.core.user.model.UserType;
import org.springframework.web.bind.annotation.PathVariable;
import ma.n3awen.core.donation.dto.DonationSearchCriteria;
import ma.n3awen.core.donation.model.DonationType;
import ma.n3awen.core.donation.service.DonationSearchService;
import ma.n3awen.core.shared.api.PageResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import lombok.RequiredArgsConstructor;
import ma.n3awen.core.donation.dto.CreateDonationRequest;
import ma.n3awen.core.donation.dto.DonationResponse;
import ma.n3awen.core.donation.dto.UpdateDonationRequest;
import ma.n3awen.core.donation.dto.PhotoUploadResponse;
import ma.n3awen.core.donation.service.DonationEditService;
import ma.n3awen.core.donation.service.DonationPhotoService;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.multipart.MultipartFile;
import java.io.IOException;
import ma.n3awen.core.donation.service.DonationService;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/donations")
public class DonationController {

    private final DonationService service;
    private final DonationSearchService searchService;
    private final DonationDetailService detailService;
    private final DonationEditService editService;
    private final DonationPhotoService photoService;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('DONOR')")
    public DonationResponse create(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody CreateDonationRequest request) {
        return service.create(UUID.fromString(jwt.getSubject()), request);
    }

    /**
     * Photo d'un don (US-08) : JPEG, PNG ou WebP de 5 Mo maximum, reconnu par son contenu, réencodé en JPEG
     * sans métadonnées. Renvoie la clé à joindre à la création ou à la modification du don.
     */
    @PostMapping(value = "/photo", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('DONOR')")
    public PhotoUploadResponse uploadPhoto(@AuthenticationPrincipal Jwt jwt,
                                           @RequestPart("file") MultipartFile file) throws IOException {
        return photoService.upload(UUID.fromString(jwt.getSubject()), file.getBytes());
    }

    /** Dons proches (US-10). Association ACTIVE uniquement : sinon 403. */
    @GetMapping
    @PreAuthorize("hasRole('ASSOCIATION')")
    public PageResponse<DonationDetailResponse> search(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam double lat,
            @RequestParam double lng,
            @RequestParam(defaultValue = "5") int radiusKm,
            @RequestParam(required = false) DonationType type,
            @RequestParam(defaultValue = "false") boolean urgent,
            @RequestParam(defaultValue = "distance") String sort,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return searchService.search(UUID.fromString(jwt.getSubject()),
                new DonationSearchCriteria(lat, lng, radiusKm, type, urgent, sort, page, size));
    }

    /**
     * Détail d'un don (US-11), tout rôle connecté. Association non ACTIVE : 403.
     * lat/lng (optionnels) : position du demandeur pour la distance ; sinon l'adresse de son compte.
     */
    @GetMapping("/{id}")
    @PreAuthorize("isAuthenticated()")
    public DonationDetailResponse detail(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID id,
            @RequestParam(required = false) Double lat,
            @RequestParam(required = false) Double lng) {
        return detailService.get(UUID.fromString(jwt.getSubject()), UserType.valueOf(jwt.getClaimAsString("role")),
                id, lat, lng);
    }

    /** Modifier son don (US-12) : donateur propriétaire, don AVAILABLE seulement (409 DONATION_NOT_EDITABLE sinon). */
    @PutMapping("/{id}")
    @PreAuthorize("hasRole('DONOR')")
    public DonationResponse update(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
                                   @Valid @RequestBody UpdateDonationRequest request) {
        return editService.update(UUID.fromString(jwt.getSubject()), id, request);
    }

    /** Annuler son don (US-12) : donateur propriétaire, don AVAILABLE seulement. Publie donation.cancelled. */
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasRole('DONOR')")
    public void cancel(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        editService.cancel(UUID.fromString(jwt.getSubject()), id);
    }
}
