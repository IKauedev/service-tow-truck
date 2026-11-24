package com.queuesystem.redis;

import com.queuesystem.domain.Counter;
import com.queuesystem.domain.QueueWeight;
import com.queuesystem.domain.Ticket;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Component;

/**
 * Waiting lines: one sorted set per queue (score = issue time, so the oldest is
 * first) plus one private line per counter for transferred tickets.
 *
 * <p>Taking the next ticket runs {@code pop-next.lua}, so two counters calling at the
 * same instant never get the same ticket, even across app instances.
 */
@Component
public class WaitingLine {

    private static final RedisScript<String> POP_NEXT =
            RedisScript.of(new ClassPathResource("redis/pop-next.lua"), String.class);

    private final StringRedisTemplate redis;

    public WaitingLine(StringRedisTemplate redis) {
        this.redis = redis;
    }

    /** Adds the ticket to the line it belongs to (its counter's private line or its queue). */
    public void add(Ticket ticket) {
        redis.opsForZSet().add(lineOf(ticket), ticket.id(), ticket.issuedAt().toEpochMilli());
    }

    public boolean remove(Ticket ticket) {
        Long removed = redis.opsForZSet().remove(lineOf(ticket), ticket.id());
        return removed != null && removed > 0;
    }

    /** 0-based position in its line, or empty when the ticket is not waiting. */
    public Optional<Long> position(Ticket ticket) {
        return Optional.ofNullable(redis.opsForZSet().rank(lineOf(ticket), ticket.id()));
    }

    public Optional<String> popNext(Counter counter) {
        List<String> keys = new ArrayList<>();
        keys.add(RedisKeys.waitingForCounter(counter.locationId(), counter.id()));
        keys.add(RedisKeys.counterRoundRobin(counter.locationId(), counter.id()));
        List<String> args = new ArrayList<>();
        args.add(counter.strategy().name());
        for (QueueWeight q : counter.queues()) {
            keys.add(RedisKeys.waiting(counter.locationId(), q.queue()));
            args.add(Integer.toString(q.weight()));
        }
        return Optional.ofNullable(redis.execute(POP_NEXT, keys, args.toArray()));
    }

    public long size(String locationId, String queue) {
        return count(RedisKeys.waiting(locationId, queue));
    }

    public long sizeForCounter(String locationId, String counterId) {
        return count(RedisKeys.waitingForCounter(locationId, counterId));
    }

    public Map<String, Long> sizes(String locationId, List<String> queues) {
        Map<String, Long> sizes = new LinkedHashMap<>();
        queues.forEach(q -> sizes.put(q, size(locationId, q)));
        return sizes;
    }

    private long count(String key) {
        Long size = redis.opsForZSet().zCard(key);
        return size == null ? 0 : size;
    }

    private static String lineOf(Ticket ticket) {
        return ticket.targetCounterId() != null
                ? RedisKeys.waitingForCounter(ticket.locationId(), ticket.targetCounterId())
                : RedisKeys.waiting(ticket.locationId(), ticket.queue());
    }
}
