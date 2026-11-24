package com.queuesystem.redis;

import com.queuesystem.domain.Counter;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Repository;

/** Stores counters as Redis hashes and keeps their ids in a set. */
@Repository
public class CounterRepository {

    private final StringRedisTemplate redis;

    public CounterRepository(StringRedisTemplate redis) {
        this.redis = redis;
    }

    public void save(Counter counter) {
        String key = RedisKeys.counter(counter.id());
        redis.opsForHash().put(key, "id", counter.id());
        redis.opsForHash().put(key, "name", counter.name());
        redis.opsForHash().put(key, "queues", String.join(",", counter.queues()));
        if (counter.currentTicketId() == null) {
            redis.opsForHash().delete(key, "currentTicketId");
        } else {
            redis.opsForHash().put(key, "currentTicketId", counter.currentTicketId());
        }
        redis.opsForSet().add(RedisKeys.COUNTERS, counter.id());
    }

    public Optional<Counter> findById(String id) {
        Map<Object, Object> h = redis.opsForHash().entries(RedisKeys.counter(id));
        if (h.isEmpty()) {
            return Optional.empty();
        }
        String queues = (String) h.getOrDefault("queues", "");
        return Optional.of(new Counter(
                (String) h.get("id"),
                (String) h.get("name"),
                queues.isBlank() ? List.of() : Arrays.asList(queues.split(",")),
                (String) h.get("currentTicketId")));
    }

    public List<Counter> findAll() {
        Set<String> ids = redis.opsForSet().members(RedisKeys.COUNTERS);
        if (ids == null) {
            return List.of();
        }
        return ids.stream()
                .map(this::findById)
                .flatMap(Optional::stream)
                .filter(Objects::nonNull)
                .sorted(Comparator.comparing(Counter::id))
                .toList();
    }

    public boolean delete(String id) {
        Boolean removed = redis.delete(RedisKeys.counter(id));
        redis.opsForSet().remove(RedisKeys.COUNTERS, id);
        return Boolean.TRUE.equals(removed);
    }
}
