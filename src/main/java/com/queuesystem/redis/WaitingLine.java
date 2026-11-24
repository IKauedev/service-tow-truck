package com.queuesystem.redis;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Component;

/**
 * The waiting lines: one sorted set per queue, scored by issue time, so the
 * oldest ticket is always first.
 *
 * <p>Taking the next ticket is done by a Lua script so two counters calling at the
 * same instant can never get the same ticket, even with several app instances.
 */
@Component
public class WaitingLine {

    private static final RedisScript<String> POP_NEXT =
            RedisScript.of(new ClassPathResource("redis/pop-next.lua"), String.class);

    private final StringRedisTemplate redis;

    public WaitingLine(StringRedisTemplate redis) {
        this.redis = redis;
    }

    public void add(String queue, String ticketId, Instant issuedAt) {
        redis.opsForZSet().add(RedisKeys.waiting(queue), ticketId, issuedAt.toEpochMilli());
    }

    public boolean remove(String queue, String ticketId) {
        Long removed = redis.opsForZSet().remove(RedisKeys.waiting(queue), ticketId);
        return removed != null && removed > 0;
    }

    /** Pops the oldest ticket of the first non-empty queue, in the given priority order. */
    public Optional<String> popNext(List<String> queuesInPriorityOrder) {
        if (queuesInPriorityOrder.isEmpty()) {
            return Optional.empty();
        }
        List<String> keys = queuesInPriorityOrder.stream().map(RedisKeys::waiting).toList();
        return Optional.ofNullable(redis.execute(POP_NEXT, keys));
    }

    /** 0-based position, or empty when the ticket is not waiting. */
    public Optional<Long> position(String queue, String ticketId) {
        return Optional.ofNullable(redis.opsForZSet().rank(RedisKeys.waiting(queue), ticketId));
    }

    public long size(String queue) {
        Long size = redis.opsForZSet().zCard(RedisKeys.waiting(queue));
        return size == null ? 0 : size;
    }

    public Map<String, Long> sizes(List<String> queues) {
        Map<String, Long> sizes = new LinkedHashMap<>();
        queues.forEach(q -> sizes.put(q, size(q)));
        return sizes;
    }
}
