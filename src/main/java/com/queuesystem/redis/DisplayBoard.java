package com.queuesystem.redis;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.queuesystem.config.QueueProperties;
import com.queuesystem.domain.Call;
import java.util.List;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/** The latest calls shown on the display board, newest first, capped at {@code displayHistory}. */
@Component
public class DisplayBoard {

    private final StringRedisTemplate redis;
    private final ObjectMapper json;
    private final int history;

    public DisplayBoard(StringRedisTemplate redis, ObjectMapper json, QueueProperties props) {
        this.redis = redis;
        this.json = json;
        this.history = props.displayHistory();
    }

    public void push(Call call) {
        try {
            redis.opsForList().leftPush(RedisKeys.DISPLAY_CALLS, json.writeValueAsString(call));
            redis.opsForList().trim(RedisKeys.DISPLAY_CALLS, 0, history - 1L);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Could not serialize call", e);
        }
    }

    public List<Call> latest() {
        List<String> raw = redis.opsForList().range(RedisKeys.DISPLAY_CALLS, 0, history - 1L);
        if (raw == null) {
            return List.of();
        }
        return raw.stream().map(this::read).toList();
    }

    private Call read(String value) {
        try {
            return json.readValue(value, Call.class);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Corrupted call on display board: " + value, e);
        }
    }
}
