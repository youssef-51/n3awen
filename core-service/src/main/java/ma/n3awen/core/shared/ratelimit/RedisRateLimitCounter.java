package ma.n3awen.core.shared.ratelimit;

import java.time.Duration;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/** Compteur partagé entre les instances du service, stocké dans Redis (INCR puis EXPIRE à la première valeur). */
@Component
@RequiredArgsConstructor
public class RedisRateLimitCounter implements RateLimitCounter {

    private final StringRedisTemplate redis;

    @Override
    public long increment(String key, Duration window) {
        Long count = redis.opsForValue().increment(key);
        if (count == null) {
            return 0;
        }
        if (count == 1L) {
            redis.expire(key, window.plusSeconds(1)); // 1 s de marge : la fenêtre est fermée par le numéro de minute
        }
        return count;
    }
}
