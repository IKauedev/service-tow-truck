package com.queuesystem.redis;

import com.queuesystem.domain.InvalidTransitionException;
import java.time.Duration;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Component;

/**
 * Short Redis lock per counter, so a double click (or two browser tabs) on the same
 * counter cannot run two operations at once. Works across app instances.
 */
@Component
public class CounterLock {

    private static final Duration TTL = Duration.ofSeconds(5);
    private static final RedisScript<Long> RELEASE = new DefaultRedisScript<>(
            "if redis.call('GET', KEYS[1]) == ARGV[1] then return redis.call('DEL', KEYS[1]) else return 0 end",
            Long.class);

    private final StringRedisTemplate redis;

    public CounterLock(StringRedisTemplate redis) {
        this.redis = redis;
    }

    public <T> T withLock(String counterId, Supplier<T> action) {
        String key = RedisKeys.counter(counterId) + ":lock";
        String token = UUID.randomUUID().toString();
        if (!Boolean.TRUE.equals(redis.opsForValue().setIfAbsent(key, token, TTL))) {
            throw new InvalidTransitionException("Counter " + counterId + " is busy with another operation, try again");
        }
        try {
            return action.get();
        } finally {
            redis.execute(RELEASE, java.util.List.of(key), token);
        }
    }
}
