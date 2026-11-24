package com.queuesystem.redis;

import com.queuesystem.domain.Location;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class LocationRepository {

    private final StringRedisTemplate redis;
    private final JsonStore store;

    public LocationRepository(StringRedisTemplate redis, JsonStore store) {
        this.redis = redis;
        this.store = store;
    }

    public void save(Location location) {
        store.put(RedisKeys.location(location.id()), location);
        redis.opsForSet().add(RedisKeys.LOCATIONS, location.id());
    }

    public Optional<Location> findById(String id) {
        return store.get(RedisKeys.location(id), Location.class);
    }

    public List<Location> findAll() {
        Set<String> ids = redis.opsForSet().members(RedisKeys.LOCATIONS);
        if (ids == null) {
            return List.of();
        }
        return ids.stream().map(this::findById).flatMap(Optional::stream)
                .sorted(Comparator.comparing(Location::name)).toList();
    }

    public void delete(String id) {
        redis.delete(RedisKeys.location(id));
        redis.opsForSet().remove(RedisKeys.LOCATIONS, id);
    }
}
