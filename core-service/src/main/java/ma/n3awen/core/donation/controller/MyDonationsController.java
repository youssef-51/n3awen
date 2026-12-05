package ma.n3awen.core.donation.controller;

import java.util.UUID;
import lombok.RequiredArgsConstructor;
import ma.n3awen.core.donation.dto.MyDonationResponse;
import ma.n3awen.core.donation.service.MyDonationsService;
import ma.n3awen.core.shared.api.PageResponse;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/me/donations")
public class MyDonationsController {

    private final MyDonationsService service;

    /** Dons du donateur connecté, du plus récent au plus ancien. */
    @GetMapping
    @PreAuthorize("hasRole('DONOR')")
    public PageResponse<MyDonationResponse> list(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return service.list(UUID.fromString(jwt.getSubject()), page, size);
    }
}
