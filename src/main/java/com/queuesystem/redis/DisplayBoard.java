package com.queuesystem.redis;

import com.queuesystem.config.AppProperties;
import com.queuesystem.domain.Call;
import java.util.List;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/** Latest calls of a location's display board, newest first. */
@Component
public class DisplayBoard {

    private final StringRedisTemplate redis;
    private final JsonStore store;
    private final int history;

    public DisplayBoard(StringRedisTemplate redis, JsonStore store, AppProperties props) {
        this.redis = redis;
        this.store = store;
        this.history = props.displayHistory();
    }

    public void push(String locationId, Call call) {
        String key = RedisKeys.display(locationId);
        redis.opsForList().leftPush(key, store.write(call));
        redis.opsForList().trim(key, 0, history - 1L);
    }

    public List<Call> latest(String locationId) {
        List<String> raw = redis.opsForList().range(RedisKeys.display(locationId), 0, history - 1L);
        return raw == null ? List.of() : raw.stream().map(v -> store.read(v, Call.class)).toList();
    }
}
