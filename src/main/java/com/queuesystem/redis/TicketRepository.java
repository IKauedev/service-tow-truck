package com.queuesystem.redis;

import com.queuesystem.domain.Ticket;
import com.queuesystem.domain.TicketStatus;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Repository;

/** Stores tickets as Redis hashes. Tickets expire after {@link #TTL} so Redis does not grow forever. */
@Repository
public class TicketRepository {

    static final Duration TTL = Duration.ofDays(2);

    private final StringRedisTemplate redis;

    public TicketRepository(StringRedisTemplate redis) {
        this.redis = redis;
    }

    public void save(Ticket ticket) {
        String key = RedisKeys.ticket(ticket.id());
        redis.opsForHash().putAll(key, toHash(ticket));
        // Fields that became null must be removed, putAll only adds.
        if (ticket.calledAt() == null) redis.opsForHash().delete(key, "calledAt");
        if (ticket.finishedAt() == null) redis.opsForHash().delete(key, "finishedAt");
        if (ticket.counterId() == null) redis.opsForHash().delete(key, "counterId");
        redis.expire(key, TTL);
    }

    public Optional<Ticket> findById(String id) {
        Map<Object, Object> hash = redis.opsForHash().entries(RedisKeys.ticket(id));
        return hash.isEmpty() ? Optional.empty() : Optional.of(fromHash(hash));
    }

    static Map<String, String> toHash(Ticket t) {
        Map<String, String> m = new HashMap<>();
        m.put("id", t.id());
        m.put("code", t.code());
        m.put("queue", t.queue());
        m.put("status", t.status().name());
        m.put("issuedAt", t.issuedAt().toString());
        m.put("callCount", Integer.toString(t.callCount()));
        if (t.calledAt() != null) m.put("calledAt", t.calledAt().toString());
        if (t.finishedAt() != null) m.put("finishedAt", t.finishedAt().toString());
        if (t.counterId() != null) m.put("counterId", t.counterId());
        return m;
    }

    static Ticket fromHash(Map<Object, Object> h) {
        return new Ticket(
                (String) h.get("id"),
                (String) h.get("code"),
                (String) h.get("queue"),
                TicketStatus.valueOf((String) h.get("status")),
                Instant.parse((String) h.get("issuedAt")),
                instant(h.get("calledAt")),
                instant(h.get("finishedAt")),
                (String) h.get("counterId"),
                Integer.parseInt((String) h.getOrDefault("callCount", "0")));
    }

    private static Instant instant(Object value) {
        return value == null ? null : Instant.parse((String) value);
    }
}
