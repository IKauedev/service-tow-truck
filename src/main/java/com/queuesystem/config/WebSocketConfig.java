package com.queuesystem.config;

import com.queuesystem.realtime.WebSocketBroadcaster;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;

@Configuration
@EnableWebSocket
public class WebSocketConfig implements WebSocketConfigurer {

    private final WebSocketBroadcaster broadcaster;

    public WebSocketConfig(WebSocketBroadcaster broadcaster) {
        this.broadcaster = broadcaster;
    }

    /** Same-origin only by default (browsers send Origin; it must match the host). */
    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        registry.addHandler(broadcaster, "/ws");
    }
}
