package ma.n3awen.core.user.controller;

import java.io.IOException;
import java.time.LocalDate;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import ma.n3awen.core.user.dto.DossierCommand;
import ma.n3awen.core.user.dto.VerificationStatusResponse;
import ma.n3awen.core.user.service.AssociationVerificationService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** Dossier de vérification de l'association connectée (US-03). Réservé au rôle ASSOCIATION. */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/associations/me/verification")
@PreAuthorize("hasRole('ASSOCIATION')")
public class AssociationController {

    private final AssociationVerificationService service;

    @GetMapping
    public VerificationStatusResponse status(@AuthenticationPrincipal Jwt jwt) {
        return service.status(UUID.fromString(jwt.getSubject()));
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public VerificationStatusResponse submit(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam(required = false) String legalName,
            @RequestParam(required = false) String registrationNumber,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate registrationDate,
            @RequestParam(required = false) String managerName,
            @RequestParam(required = false) String managerPhone,
            @RequestParam(required = false) String distributionAddress,
            @RequestParam(required = false) MultipartFile document) throws IOException {
        byte[] bytes = document == null ? null : document.getBytes();
        return service.submit(UUID.fromString(jwt.getSubject()), new DossierCommand(legalName, registrationNumber,
                registrationDate, managerName, managerPhone, distributionAddress, bytes));
    }
}
