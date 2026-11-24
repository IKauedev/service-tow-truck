package com.queuesystem.realtime;

import com.queuesystem.domain.QueueEvent;
import com.queuesystem.redis.JsonStore;
import com.queuesystem.redis.RedisKeys;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.Message;
import org.springframework.data.redis.connection.MessageListener;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.listener.ChannelTopic;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;

/** Receives events from the Redis channel and hands them to every transport (SSE, WebSocket). */
@Configuration
public class RedisEventListener implements MessageListener {

    private static final Logger log = LoggerFactory.getLogger(RedisEventListener.class);

    private final List<EventSink> sinks;
    private final JsonStore json;

    public RedisEventListener(List<EventSink> sinks, JsonStore json) {
        this.sinks = sinks;
        this.json = json;
    }

    @Bean
    RedisMessageListenerContainer redisListenerContainer(RedisConnectionFactory factory) {
        RedisMessageListenerContainer container = new RedisMessageListenerContainer();
        container.setConnectionFactory(factory);
        container.addMessageListener(this, new ChannelTopic(RedisKeys.EVENTS_CHANNEL));
        return container;
    }

    @Override
    public void onMessage(Message message, byte[] pattern) {
        String body = new String(message.getBody(), StandardCharsets.UTF_8);
        QueueEvent event;
        try {
            event = json.read(body, QueueEvent.class);
        } catch (RuntimeException e) {
            log.warn("Ignoring malformed event: {}", body, e);
            return;
        }
        for (EventSink sink : sinks) {
            try {
                sink.deliver(event);
            } catch (RuntimeException e) {
                log.warn("{} failed to deliver {}", sink.getClass().getSimpleName(), event.type(), e);
            }
        }
    }
}
