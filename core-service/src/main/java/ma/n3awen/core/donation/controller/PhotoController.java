package ma.n3awen.core.donation.controller;

import java.time.Duration;
import lombok.RequiredArgsConstructor;
import ma.n3awen.core.donation.service.DonationPhotoService;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Lecture des photos de dons (US-08), sans authentification pour que <img> fonctionne.
 * Une photo de nourriture n'est pas une donnée personnelle ; les clés contiennent des UUID non devinables,
 * et seules les clés au format {@code photos/<uuid>/<uuid>.jpg} sont servies (jamais un chemin libre).
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/photos")
public class PhotoController {

    private final DonationPhotoService service;

    @GetMapping("/{donorId}/{file}")
    public ResponseEntity<byte[]> get(@PathVariable String donorId, @PathVariable String file) {
        return service.read("photos/" + donorId + "/" + file)
                .map(bytes -> ResponseEntity.ok()
                        .contentType(MediaType.IMAGE_JPEG)
                        .cacheControl(CacheControl.maxAge(Duration.ofDays(365)).cachePublic().immutable())
                        .header("X-Content-Type-Options", "nosniff")
                        .body(bytes))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }
}
