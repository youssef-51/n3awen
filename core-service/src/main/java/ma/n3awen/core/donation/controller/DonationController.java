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
import ma.n3awen.core.donation.service.DonationService;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PostMapping;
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

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('DONOR')")
    public DonationResponse create(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody CreateDonationRequest request) {
        return service.create(UUID.fromString(jwt.getSubject()), request);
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
}
