package com.queuesystem.redis;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Optional;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/** Small helper to keep values as JSON strings. */
@Component
public class JsonStore {

    private final StringRedisTemplate redis;
    private final ObjectMapper json;

    public JsonStore(StringRedisTemplate redis, ObjectMapper json) {
        this.redis = redis;
        this.json = json;
    }

    public void put(String key, Object value) {
        redis.opsForValue().set(key, write(value));
    }

    public <T> Optional<T> get(String key, Class<T> type) {
        return Optional.ofNullable(redis.opsForValue().get(key)).map(v -> read(v, type));
    }

    public String write(Object value) {
        try {
            return json.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Could not serialize " + value.getClass().getSimpleName(), e);
        }
    }

    public <T> T read(String value, Class<T> type) {
        try {
            return json.readValue(value, type);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Corrupted " + type.getSimpleName() + " in Redis", e);
        }
    }
}
