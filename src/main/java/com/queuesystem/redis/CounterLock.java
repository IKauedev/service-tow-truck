package com.queuesystem.redis;

import com.queuesystem.domain.ErrorCode;
import com.queuesystem.domain.QueueException;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Component;

/**
 * Short Redis lock per counter, so a double click (or two tabs) cannot run two
 * operations on the same counter at once. Works across app instances.
 */
@Component
public class CounterLock {

    private static final Duration TTL = Duration.ofSeconds(5);
    private static final RedisScript<Long> RELEASE = RedisScript.of(
            "if redis.call('GET', KEYS[1]) == ARGV[1] then return redis.call('DEL', KEYS[1]) else return 0 end",
            Long.class);

    private final StringRedisTemplate redis;

    public CounterLock(StringRedisTemplate redis) {
        this.redis = redis;
    }

    public <T> T withLock(String locationId, String counterId, Supplier<T> action) {
        String key = RedisKeys.counterLock(locationId, counterId);
        String token = UUID.randomUUID().toString();
        if (!Boolean.TRUE.equals(redis.opsForValue().setIfAbsent(key, token, TTL))) {
            throw new QueueException(ErrorCode.COUNTER_BUSY,
                    "Counter " + counterId + " is busy with another operation", Map.of("counter", counterId));
        }
        try {
            return action.get();
        } finally {
            redis.execute(RELEASE, List.of(key), token);
        }
    }
}
