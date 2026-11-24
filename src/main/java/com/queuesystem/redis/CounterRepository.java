package com.queuesystem.redis;

import com.queuesystem.domain.Counter;
import com.queuesystem.domain.CounterStatus;
import com.queuesystem.domain.QueueWeight;
import com.queuesystem.domain.SelectionStrategy;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Repository;

/** Counters as Redis hashes, one id set per location. */
@Repository
public class CounterRepository {

    private final StringRedisTemplate redis;

    public CounterRepository(StringRedisTemplate redis) {
        this.redis = redis;
    }

    public void save(Counter counter) {
        String key = RedisKeys.counter(counter.locationId(), counter.id());
        Map<String, String> hash = new HashMap<>();
        hash.put("id", counter.id());
        hash.put("locationId", counter.locationId());
        hash.put("name", counter.name());
        hash.put("queues", counter.queues().stream().map(QueueWeight::serialize).collect(Collectors.joining(",")));
        hash.put("strategy", counter.strategy().name());
        hash.put("status", counter.status().name());
        redis.opsForHash().putAll(key, hash);
        if (counter.currentTicketId() == null) {
            redis.opsForHash().delete(key, "currentTicketId");
        } else {
            redis.opsForHash().put(key, "currentTicketId", counter.currentTicketId());
        }
        redis.opsForSet().add(RedisKeys.counters(counter.locationId()), counter.id());
    }

    public Optional<Counter> findById(String locationId, String id) {
        Map<Object, Object> h = redis.opsForHash().entries(RedisKeys.counter(locationId, id));
        if (h.isEmpty()) {
            return Optional.empty();
        }
        String queues = (String) h.getOrDefault("queues", "");
        return Optional.of(new Counter(
                (String) h.get("locationId"),
                (String) h.get("id"),
                (String) h.get("name"),
                queues.isBlank() ? List.of() : Arrays.stream(queues.split(",")).map(QueueWeight::parse).toList(),
                SelectionStrategy.valueOf((String) h.getOrDefault("strategy", SelectionStrategy.STRICT_PRIORITY.name())),
                CounterStatus.valueOf((String) h.getOrDefault("status", CounterStatus.OPEN.name())),
                (String) h.get("currentTicketId")));
    }

    public List<Counter> findAll(String locationId) {
        Set<String> ids = redis.opsForSet().members(RedisKeys.counters(locationId));
        if (ids == null) {
            return List.of();
        }
        return ids.stream().map(id -> findById(locationId, id)).flatMap(Optional::stream)
                .sorted(Comparator.comparing(Counter::id)).toList();
    }

    public void delete(String locationId, String id) {
        redis.delete(List.of(
                RedisKeys.counter(locationId, id),
                RedisKeys.counterRoundRobin(locationId, id),
                RedisKeys.waitingForCounter(locationId, id)));
        redis.opsForSet().remove(RedisKeys.counters(locationId), id);
    }

    /** Forgets the weighted round-robin position, e.g. after the counter's queues change. */
    public void resetRoundRobin(String locationId, String id) {
        redis.delete(RedisKeys.counterRoundRobin(locationId, id));
    }
}
