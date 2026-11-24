package com.queuesystem.realtime;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.queuesystem.domain.QueueEvent;
import com.queuesystem.redis.RedisKeys;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/**
 * Publishes events on a Redis channel. Every app instance (including this one)
 * receives them in {@link RedisEventListener} and forwards them to its own SSE clients,
 * so the system scales horizontally without sticky sessions.
 */
@Component
public class EventPublisher {

    private final StringRedisTemplate redis;
    private final ObjectMapper json;

    public EventPublisher(StringRedisTemplate redis, ObjectMapper json) {
        this.redis = redis;
        this.json = json;
    }

    public void publish(QueueEvent event) {
        try {
            redis.convertAndSend(RedisKeys.EVENTS_CHANNEL, json.writeValueAsString(event));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Could not serialize event", e);
        }
    }
}
