package ma.n3awen.core.user.controller;

import jakarta.validation.Valid;
import java.io.IOException;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import ma.n3awen.core.donation.dto.PhotoUploadResponse;
import ma.n3awen.core.donation.service.DonationPhotoService;
import ma.n3awen.core.user.dto.AccessTokenResponse;
import ma.n3awen.core.user.dto.ChangePasswordRequest;
import ma.n3awen.core.user.dto.UpdateProfileRequest;
import ma.n3awen.core.user.dto.UserProfileResponse;
import ma.n3awen.core.user.service.AccountDeletionService;
import ma.n3awen.core.user.service.PasswordService;
import ma.n3awen.core.user.service.UserProfileService;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** US-04 : profil de l'utilisateur connecté (tous les rôles). */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/users/me")
public class UserProfileController {

    private final UserProfileService service;
    private final DonationPhotoService photos;
    private final AccountDeletionService deletion;
    private final PasswordService passwords;
    private final RefreshCookie refreshCookie;

    @GetMapping
    public UserProfileResponse get(@AuthenticationPrincipal Jwt jwt) {
        return service.get(UUID.fromString(jwt.getSubject()));
    }

    @PatchMapping
    public UserProfileResponse update(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody UpdateProfileRequest request) {
        return service.update(UUID.fromString(jwt.getSubject()), request);
    }

    /**
     * Change le mot de passe (ancien mot de passe exigé). Les autres appareils sont déconnectés ; la réponse contient
     * une nouvelle session pour celui-ci.
     */
    @PostMapping("/password")
    public ResponseEntity<AccessTokenResponse> changePassword(@AuthenticationPrincipal Jwt jwt,
                                                              @Valid @RequestBody ChangePasswordRequest request) {
        return refreshCookie.session(
                passwords.change(UUID.fromString(jwt.getSubject()), request.currentPassword(), request.newPassword()));
    }

    /** US-06 : suppression du compte (données anonymisées, historique conservé sans nom). */
    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@AuthenticationPrincipal Jwt jwt) {
        deletion.delete(UUID.fromString(jwt.getSubject()));
    }

    /**
     * Photo de profil : mêmes règles que la photo d'un don (JPEG, PNG ou WebP, 5 Mo, réencodée sans EXIF).
     * Renvoie la clé à joindre ensuite à PATCH /api/users/me.
     */
    @PostMapping(value = "/photo", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public PhotoUploadResponse uploadPhoto(@AuthenticationPrincipal Jwt jwt,
                                           @RequestPart("file") MultipartFile file) throws IOException {
        return photos.upload(UUID.fromString(jwt.getSubject()), file.getBytes());
    }
}
