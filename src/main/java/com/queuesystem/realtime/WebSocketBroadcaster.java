package com.queuesystem.realtime;

import com.queuesystem.domain.Location;
import com.queuesystem.domain.QueueEvent;
import com.queuesystem.redis.JsonStore;
import com.queuesystem.service.DisplayService;
import com.queuesystem.service.LocationService;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import java.io.IOException;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.PingMessage;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.ConcurrentWebSocketSessionDecorator;
import org.springframework.web.socket.handler.TextWebSocketHandler;
import org.springframework.web.util.UriComponentsBuilder;

/**
 * Plain WebSocket endpoint {@code /ws?location={id}} (no STOMP, so any client works).
 *
 * <p>Server → client: {@code {"type":"SNAPSHOT","data":{...}}} on connect, then
 * {@code {"type":"<event type>","data":<QueueEvent>}} for every event of the location.
 * Client → server: {@code {"type":"ping"}} is answered with {@code {"type":"pong"}}.
 */
@Component
public class WebSocketBroadcaster extends TextWebSocketHandler implements EventSink {

    private static final Logger log = LoggerFactory.getLogger(WebSocketBroadcaster.class);
    private static final int SEND_TIME_LIMIT_MS = 5_000;
    private static final int BUFFER_LIMIT_BYTES = 512 * 1024;

    private record Client(String locationId, WebSocketSession session) {}

    private final Map<String, Client> clients = new ConcurrentHashMap<>();
    private final LocationService locations;
    private final DisplayService display;
    private final JsonStore json;

    public WebSocketBroadcaster(LocationService locations, DisplayService display, JsonStore json, MeterRegistry registry) {
        this.locations = locations;
        this.display = display;
        this.json = json;
        Gauge.builder("queue.realtime.clients", this, WebSocketBroadcaster::clientCount)
                .tag("transport", "websocket")
                .register(registry);
    }

    @Override
    public void afterConnectionEstablished(WebSocketSession session) throws IOException {
        String locationId = session.getUri() == null ? null
                : UriComponentsBuilder.fromUri(session.getUri()).build().getQueryParams().getFirst("location");
        if (locationId == null || !locationId.matches(Location.ID_PATTERN) || !locations.exists(locationId)) {
            session.close(CloseStatus.POLICY_VIOLATION.withReason("unknown location"));
            return;
        }
        // Sending is not thread-safe on a raw session; the decorator serializes it.
        WebSocketSession safe = new ConcurrentWebSocketSessionDecorator(session, SEND_TIME_LIMIT_MS, BUFFER_LIMIT_BYTES);
        clients.put(session.getId(), new Client(locationId, safe));
        send(safe, "SNAPSHOT", display.snapshot(locationId));
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) {
        Client client = clients.get(session.getId());
        if (client != null && message.getPayload().contains("\"ping\"")) {
            send(client.session(), "pong", null);
        }
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        clients.remove(session.getId());
    }

    @Override
    public void handleTransportError(WebSocketSession session, Throwable exception) {
        clients.remove(session.getId());
    }

    @Override
    public void deliver(QueueEvent event) {
        clients.values().stream()
                .filter(c -> c.locationId().equals(event.locationId()))
                .forEach(c -> send(c.session(), event.type().name(), event));
    }

    /** WebSocket ping frames keep idle connections alive through proxies. */
    @Scheduled(fixedRateString = "PT25S")
    public void heartbeat() {
        clients.values().forEach(c -> {
            try {
                c.session().sendMessage(new PingMessage());
            } catch (IOException | IllegalStateException e) {
                clients.remove(c.session().getId());
            }
        });
    }

    @Override
    public int clientCount() {
        return clients.size();
    }

    private void send(WebSocketSession session, String type, Object data) {
        String payload = json.write(data == null ? Map.of("type", type) : Map.of("type", type, "data", data));
        try {
            session.sendMessage(new TextMessage(payload));
        } catch (IOException | IllegalStateException e) {
            log.debug("Dropping WebSocket client {}: {}", session.getId(), e.getMessage());
            clients.remove(session.getId());
        }
    }
}
