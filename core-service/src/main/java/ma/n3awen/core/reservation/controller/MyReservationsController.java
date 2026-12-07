package ma.n3awen.core.reservation.controller;

import java.util.UUID;
import lombok.RequiredArgsConstructor;
import ma.n3awen.core.reservation.dto.MyReservationResponse;
import ma.n3awen.core.reservation.service.MyReservationsService;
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
@RequestMapping("/api/me/reservations")
public class MyReservationsController {

    private final MyReservationsService service;

    /** Réservations de l'association connectée, de la plus récente à la plus ancienne. */
    @GetMapping
    @PreAuthorize("hasRole('ASSOCIATION')")
    public PageResponse<MyReservationResponse> list(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return service.list(UUID.fromString(jwt.getSubject()), page, size);
    }
}
