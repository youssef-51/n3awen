package ma.n3awen.gateway.ratelimit;

import java.time.Duration;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;

/** Compteur partagé entre les instances de la gateway, stocké dans Redis (INCR puis EXPIRE à la première valeur). */
@Component
public class RedisRateLimitCounter implements RateLimitCounter {

    private final ReactiveStringRedisTemplate redis;

    public RedisRateLimitCounter(ReactiveStringRedisTemplate redis) {
        this.redis = redis;
    }

    @Override
    public Mono<Long> increment(String key, Duration window) {
        return redis.opsForValue().increment(key).flatMap(count -> count == 1L
                ? redis.expire(key, window.plusSeconds(1)).thenReturn(count) // 1 s de marge : la clé porte la minute
                : Mono.just(count));
    }
}
