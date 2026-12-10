package ma.n3awen.core.user.controller;

import java.time.Duration;
import java.util.List;
import ma.n3awen.core.shared.geo.Quartiers;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Liste des quartiers pour les listes déroulantes (inscription, profil). Sans authentification : l'inscription en a besoin. */
@RestController
@RequestMapping("/api/public/quartiers")
public class QuartierController {

    @GetMapping
    public ResponseEntity<List<String>> quartiers() {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.maxAge(Duration.ofHours(1)).cachePublic())
                .body(Quartiers.ALL);
    }
}
