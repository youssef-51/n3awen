package ma.n3awen.core.reservation.controller;

import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import ma.n3awen.core.reservation.dto.AdminDisputeDecisionRequest;
import ma.n3awen.core.reservation.dto.DisputeAnswerRequest;
import ma.n3awen.core.reservation.dto.DisputeRequest;
import ma.n3awen.core.reservation.dto.PendingDisputeResponse;
import ma.n3awen.core.reservation.service.ReservationDisputeService;
import ma.n3awen.core.shared.api.PageResponse;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Réclamation « j'étais sur place » (N3W-51). Les routes /api/admin/** sont réservées à ADMIN par SecurityConfig. */
@RestController
@RequiredArgsConstructor
public class ReservationDisputeController {

    private final ReservationDisputeService service;

    /** L'association conteste une non-collecte sous 24 h. */
    @PostMapping("/api/reservations/{id}/dispute")
    @PreAuthorize("hasRole('ASSOCIATION')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void open(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
                     @Valid @RequestBody(required = false) DisputeRequest body) {
        service.open(UUID.fromString(jwt.getSubject()), id, body == null ? null : body.reason());
    }

    /** Le donateur confirme ou refuse. */
    @PostMapping("/api/reservations/{id}/dispute/respond")
    @PreAuthorize("hasRole('DONOR')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void respond(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
                        @Valid @RequestBody DisputeAnswerRequest body) {
        service.respond(UUID.fromString(jwt.getSubject()), id, body.confirm());
    }

    @GetMapping("/api/admin/disputes")
    public PageResponse<PendingDisputeResponse> pending(@RequestParam(defaultValue = "0") int page,
                                                        @RequestParam(defaultValue = "20") int size) {
        return service.listPending(page, size);
    }

    @PostMapping("/api/admin/disputes/{reservationId}/resolve")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void resolve(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID reservationId,
                        @Valid @RequestBody AdminDisputeDecisionRequest body) {
        service.resolveByAdmin(UUID.fromString(jwt.getSubject()), reservationId, body.accept());
    }
}
