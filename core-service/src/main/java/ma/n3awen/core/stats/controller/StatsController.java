package ma.n3awen.core.stats.controller;

import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import ma.n3awen.core.stats.dto.StatsDtos.AdminStats;
import ma.n3awen.core.stats.dto.StatsDtos.MyStats;
import ma.n3awen.core.stats.dto.StatsDtos.PublicDonation;
import ma.n3awen.core.stats.dto.StatsDtos.PublicImpact;
import ma.n3awen.core.stats.service.StatsService;
import ma.n3awen.core.user.model.UserType;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** US-27 (N3W-40) : tableaux de bord. */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api")
public class StatsController {

    private final StatsService service;

    @GetMapping("/me/stats")
    @PreAuthorize("hasAnyRole('DONOR', 'ASSOCIATION')")
    public MyStats mine(@AuthenticationPrincipal Jwt jwt) {
        return service.mine(UUID.fromString(jwt.getSubject()), UserType.valueOf(jwt.getClaimAsString("role")));
    }

    @GetMapping("/admin/stats")
    @PreAuthorize("hasRole('ADMIN')")
    public AdminStats platform(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return service.platform(from, to);
    }

    /** Sans authentification (page d'accueil). Mise en cache d'une minute : ce sont des totaux. */
    @GetMapping("/public/impact")
    public ResponseEntity<PublicImpact> publicImpact() {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.maxAge(Duration.ofMinutes(1)).cachePublic())
                .body(service.publicImpact());
    }

    /** Sans authentification (page d'accueil) : les trois derniers dons, sans donnée personnelle. Cache d'une minute. */
    @GetMapping("/public/latest-donations")
    public ResponseEntity<List<PublicDonation>> latestDonations() {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.maxAge(Duration.ofMinutes(1)).cachePublic())
                .body(service.latestDonations());
    }
}
