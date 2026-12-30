package ma.n3awen.core.shared.ratelimit;

import java.time.Duration;

/** Compteur à fenêtre fixe : combien de fois une clé a été vue depuis le début de sa fenêtre. */
public interface RateLimitCounter {

    /** Ajoute 1 à la clé (créée avec une durée de vie {@code window} si elle n'existe pas) et renvoie le total. */
    long increment(String key, Duration window);
}
