package ma.n3awen.core.reservation.controller;

import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import ma.n3awen.core.reservation.dto.CollectRequest;
import ma.n3awen.core.reservation.dto.CollectResponse;
import ma.n3awen.core.reservation.dto.ReservationResponse;
import ma.n3awen.core.reservation.service.ReservationCancelService;
import ma.n3awen.core.reservation.service.ReservationCollectService;
import ma.n3awen.core.reservation.service.ReservationQrService;
import ma.n3awen.core.reservation.service.ReservationService;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api")
public class ReservationController {

    private final ReservationService service;
    private final ReservationCollectService collectService;
    private final ReservationCancelService cancelService;
    private final ReservationQrService qrService;

    /**
     * Réserver un don (US-15). Idempotency-Key obligatoire : la même clé renvoie la même réservation (200, sans le
     * code de collecte) ; une nouvelle réservation répond 201 avec le code, affiché une seule fois.
     */
    @PostMapping("/donations/{id}/reservations")
    @PreAuthorize("hasRole('ASSOCIATION')")
    public ResponseEntity<ReservationResponse> reserve(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID id,
            @RequestHeader("Idempotency-Key") UUID idempotencyKey) {
        var result = service.reserve(UUID.fromString(jwt.getSubject()), id, idempotencyKey);
        return ResponseEntity.status(result.created() ? HttpStatus.CREATED : HttpStatus.OK).body(result.reservation());
    }

    /** « Ma réservation » : statut et heure d'expiration (le serveur est la référence pour le compte à rebours). */
    @GetMapping("/reservations/{id}")
    @PreAuthorize("hasRole('ASSOCIATION')")
    public ReservationResponse get(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        return service.get(UUID.fromString(jwt.getSubject()), id);
    }

    /**
     * QR code de collecte (US-19) en PNG, pour l'association qui a fait la réservation. 409 si la réservation
     * n'est plus active ou si son délai est écoulé. Jamais mis en cache : le jeton ne doit pas traîner sur un disque.
     */
    @GetMapping("/reservations/{id}/qr")
    @PreAuthorize("hasRole('ASSOCIATION')")
    public ResponseEntity<byte[]> qr(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        return ResponseEntity.ok()
                .contentType(MediaType.IMAGE_PNG)
                .cacheControl(CacheControl.noStore())
                .body(qrService.png(UUID.fromString(jwt.getSubject()), id));
    }

    /**
     * Confirmer la collecte (US-18), par le donateur du don : il saisit le code que l'association lui dicte.
     * Corps : {@code code} (6 chiffres) ou {@code qrToken} (lu dans le QR de l'association, N3W-25), pas les deux.
     * Code faux : 422 INVALID_PICKUP_CODE ; QR falsifié : 422 INVALID_QR_TOKEN ; 5 essais faux de suite (codes et QR
     * confondus) : 429 PICKUP_CODE_LOCKED pendant 5 minutes ; réservation déjà collectée : 409.
     */
    @PostMapping("/reservations/{id}/collect")
    @PreAuthorize("hasRole('DONOR')")
    public CollectResponse collect(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID id,
            @Valid @RequestBody CollectRequest request) {
        return collectService.collect(UUID.fromString(jwt.getSubject()), id, request.code(), request.qrToken());
    }

    /**
     * Annuler une réservation (US-20), par l'association qui l'a faite ou par le donateur du don. Le don redevient
     * disponible et l'autre partie est prévenue. Jamais comptée comme une non-collecte. Une réservation dont le
     * délai est écoulé ne s'annule plus (409 RESERVATION_EXPIRED) : le serveur la libère lui-même.
     */
    @DeleteMapping("/reservations/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasAnyRole('ASSOCIATION','DONOR')")
    public void cancel(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        cancelService.cancel(UUID.fromString(jwt.getSubject()), id);
    }
}
