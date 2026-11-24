package com.queuesystem.redis;

import com.queuesystem.domain.Ticket;
import com.queuesystem.domain.TicketStatus;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Repository;

/** Tickets as Redis hashes. Tickets and tokens expire after {@link #TTL}. */
@Repository
public class TicketRepository {

    static final Duration TTL = Duration.ofDays(2);
    private static final List<String> OPTIONAL_FIELDS =
            List.of("calledAt", "startedAt", "finishedAt", "counterId", "targetCounterId");

    private final StringRedisTemplate redis;

    public TicketRepository(StringRedisTemplate redis) {
        this.redis = redis;
    }

    public void save(Ticket ticket) {
        String key = RedisKeys.ticket(ticket.locationId(), ticket.id());
        Map<String, String> hash = toHash(ticket);
        redis.opsForHash().putAll(key, hash);
        Object[] cleared = OPTIONAL_FIELDS.stream().filter(f -> !hash.containsKey(f)).toArray();
        if (cleared.length > 0) {
            redis.opsForHash().delete(key, cleared);
        }
        redis.expire(key, TTL);
        if (ticket.publicToken() != null) {
            redis.opsForValue().set(RedisKeys.token(ticket.publicToken()),
                    ticket.locationId() + "/" + ticket.id(), TTL);
        }
    }

    public Optional<Ticket> findById(String locationId, String id) {
        Map<Object, Object> hash = redis.opsForHash().entries(RedisKeys.ticket(locationId, id));
        return hash.isEmpty() ? Optional.empty() : Optional.of(fromHash(hash));
    }

    public Optional<Ticket> findByPublicToken(String token) {
        String ref = redis.opsForValue().get(RedisKeys.token(token));
        if (ref == null) {
            return Optional.empty();
        }
        int sep = ref.indexOf('/');
        return findById(ref.substring(0, sep), ref.substring(sep + 1));
    }

    static Map<String, String> toHash(Ticket t) {
        Map<String, String> m = new HashMap<>();
        m.put("id", t.id());
        m.put("code", t.code());
        m.put("locationId", t.locationId());
        m.put("queue", t.queue());
        m.put("status", t.status().name());
        m.put("issuedAt", t.issuedAt().toString());
        m.put("callCount", Integer.toString(t.callCount()));
        m.put("transferCount", Integer.toString(t.transferCount()));
        putIfPresent(m, "calledAt", t.calledAt());
        putIfPresent(m, "startedAt", t.startedAt());
        putIfPresent(m, "finishedAt", t.finishedAt());
        putIfPresent(m, "counterId", t.counterId());
        putIfPresent(m, "targetCounterId", t.targetCounterId());
        putIfPresent(m, "publicToken", t.publicToken());
        return m;
    }

    static Ticket fromHash(Map<Object, Object> h) {
        return new Ticket(
                str(h, "id"),
                str(h, "code"),
                str(h, "locationId"),
                str(h, "queue"),
                TicketStatus.valueOf(str(h, "status")),
                Instant.parse(str(h, "issuedAt")),
                instant(h, "calledAt"),
                instant(h, "startedAt"),
                instant(h, "finishedAt"),
                str(h, "counterId"),
                str(h, "targetCounterId"),
                Integer.parseInt((String) h.getOrDefault("callCount", "0")),
                Integer.parseInt((String) h.getOrDefault("transferCount", "0")),
                str(h, "publicToken"));
    }

    private static void putIfPresent(Map<String, String> m, String field, Object value) {
        if (value != null) {
            m.put(field, value.toString());
        }
    }

    private static String str(Map<Object, Object> h, String field) {
        return (String) h.get(field);
    }

    private static Instant instant(Map<Object, Object> h, String field) {
        Object value = h.get(field);
        return value == null ? null : Instant.parse((String) value);
    }
}
