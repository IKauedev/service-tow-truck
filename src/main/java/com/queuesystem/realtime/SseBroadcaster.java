package com.queuesystem.realtime;

import com.queuesystem.domain.QueueEvent;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import java.io.IOException;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/** Server-Sent Events clients of this instance (display boards, counters, kiosks), per location. */
@Component
public class SseBroadcaster implements EventSink {

    private static final Logger log = LoggerFactory.getLogger(SseBroadcaster.class);
    /** 0 = no server-side timeout; dead clients are dropped when a send fails. */
    private static final long NO_TIMEOUT = 0L;

    /** emitter → location id */
    private final Map<SseEmitter, String> emitters = new ConcurrentHashMap<>();

    public SseBroadcaster(MeterRegistry registry) {
        Gauge.builder("queue.realtime.clients", this, SseBroadcaster::clientCount)
                .tag("transport", "sse")
                .register(registry);
    }

    public SseEmitter connect(String locationId, Consumer<SseEmitter> onConnect) {
        SseEmitter emitter = new SseEmitter(NO_TIMEOUT);
        emitter.onCompletion(() -> emitters.remove(emitter));
        emitter.onTimeout(() -> emitters.remove(emitter));
        emitter.onError(e -> emitters.remove(emitter));
        emitters.put(emitter, locationId);
        onConnect.accept(emitter);
        return emitter;
    }

    @Override
    public void deliver(QueueEvent event) {
        emitters.forEach((emitter, location) -> {
            if (location.equals(event.locationId())) {
                send(emitter, SseEmitter.event().name(event.type().name()).data(event, MediaType.APPLICATION_JSON));
            }
        });
    }

    /** Comment line so proxies and load balancers keep idle connections open. */
    @Scheduled(fixedRateString = "PT15S")
    public void heartbeat() {
        emitters.keySet().forEach(emitter -> send(emitter, SseEmitter.event().comment("heartbeat")));
    }

    @Override
    public int clientCount() {
        return emitters.size();
    }

    private void send(SseEmitter emitter, SseEmitter.SseEventBuilder event) {
        try {
            emitter.send(event);
        } catch (IOException | IllegalStateException e) {
            log.debug("Dropping disconnected SSE client: {}", e.getMessage());
            emitters.remove(emitter);
            emitter.completeWithError(e);
        }
    }
}
