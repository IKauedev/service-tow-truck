package com.queuesystem.realtime;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.queuesystem.domain.QueueEvent;
import com.queuesystem.redis.RedisKeys;
import java.nio.charset.StandardCharsets;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.Message;
import org.springframework.data.redis.connection.MessageListener;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.listener.ChannelTopic;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;

/** Receives events from the Redis channel and hands them to the SSE broadcaster. */
@Configuration
public class RedisEventListener implements MessageListener {

    private static final Logger log = LoggerFactory.getLogger(RedisEventListener.class);

    private final SseBroadcaster broadcaster;
    private final ObjectMapper json;

    public RedisEventListener(SseBroadcaster broadcaster, ObjectMapper json) {
        this.broadcaster = broadcaster;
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
        try {
            broadcaster.broadcast(json.readValue(body, QueueEvent.class));
        } catch (Exception e) {
            log.warn("Ignoring malformed event: {}", body, e);
        }
    }
}
