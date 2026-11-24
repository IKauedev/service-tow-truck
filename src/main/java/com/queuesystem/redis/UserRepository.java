package com.queuesystem.redis;

import com.queuesystem.domain.User;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class UserRepository {

    private final StringRedisTemplate redis;
    private final JsonStore store;

    public UserRepository(StringRedisTemplate redis, JsonStore store) {
        this.redis = redis;
        this.store = store;
    }

    public void save(User user) {
        store.put(RedisKeys.user(user.username()), user);
        redis.opsForSet().add(RedisKeys.USERS, user.username());
    }

    public Optional<User> findByUsername(String username) {
        return store.get(RedisKeys.user(username), User.class);
    }

    public List<User> findAll() {
        Set<String> names = redis.opsForSet().members(RedisKeys.USERS);
        if (names == null) {
            return List.of();
        }
        return names.stream().map(this::findByUsername).flatMap(Optional::stream)
                .sorted(Comparator.comparing(User::username)).toList();
    }

    public boolean isEmpty() {
        Long size = redis.opsForSet().size(RedisKeys.USERS);
        return size == null || size == 0;
    }

    public void delete(String username) {
        redis.delete(RedisKeys.user(username));
        redis.opsForSet().remove(RedisKeys.USERS, username);
    }
}
