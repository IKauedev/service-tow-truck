package com.queuesystem.service;

import com.queuesystem.domain.Counter;
import com.queuesystem.domain.Location;
import com.queuesystem.domain.QueueEvent;
import com.queuesystem.domain.Ticket;
import com.queuesystem.redis.JsonStore;
import com.queuesystem.redis.RedisKeys;
import com.queuesystem.redis.WaitingLine;
import java.time.Instant;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/**
 * Publishes events on a Redis channel. Every app instance (this one included)
 * receives them and forwards them to its own SSE and WebSocket clients.
 */
@Component
public class EventPublisher {

    private final StringRedisTemplate redis;
    private final JsonStore json;
    private final WaitingLine waitingLine;

    public EventPublisher(StringRedisTemplate redis, JsonStore json, WaitingLine waitingLine) {
        this.redis = redis;
        this.json = json;
        this.waitingLine = waitingLine;
    }

    public void publish(QueueEvent.Type type, Location location, Ticket ticket, Counter counter, Instant at) {
        QueueEvent event = new QueueEvent(type, location.id(), ticket, counter,
                waitingLine.sizes(location.id(), location.queueCodes()), at);
        redis.convertAndSend(RedisKeys.EVENTS_CHANNEL, json.write(event));
    }
}
