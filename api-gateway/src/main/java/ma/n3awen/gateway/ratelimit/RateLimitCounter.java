package ma.n3awen.gateway.ratelimit;

import java.time.Duration;
import reactor.core.publisher.Mono;

/** Compteur à fenêtre fixe : combien de fois une clé a été vue depuis le début de sa fenêtre. */
public interface RateLimitCounter {

    /** Ajoute 1 à la clé (créée avec une durée de vie {@code window} si elle n'existe pas) et renvoie le total. */
    Mono<Long> increment(String key, Duration window);
}
