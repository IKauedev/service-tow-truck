package com.queuesystem.realtime;

import com.queuesystem.domain.QueueEvent;
import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * Keeps the SSE connections of this instance (display boards, counters, kiosks)
 * and pushes every event to all of them.
 */
@Component
public class SseBroadcaster {

    private static final Logger log = LoggerFactory.getLogger(SseBroadcaster.class);
    /** 0 = no server-side timeout; dead clients are dropped when a send fails. */
    private static final long NO_TIMEOUT = 0L;
    static final Duration HEARTBEAT = Duration.ofSeconds(15);

    private final List<SseEmitter> emitters = new CopyOnWriteArrayList<>();

    /** Registers a new client and lets the caller send it an initial snapshot. */
    public SseEmitter connect(Consumer<SseEmitter> onConnect) {
        SseEmitter emitter = new SseEmitter(NO_TIMEOUT);
        emitter.onCompletion(() -> emitters.remove(emitter));
        emitter.onTimeout(() -> emitters.remove(emitter));
        emitter.onError(e -> emitters.remove(emitter));
        emitters.add(emitter);
        onConnect.accept(emitter);
        return emitter;
    }

    public void broadcast(QueueEvent event) {
        send(SseEmitter.event().name(event.type().name()).data(event, MediaType.APPLICATION_JSON));
    }

    /** Comment line every few seconds so proxies and load balancers keep the connection open. */
    @Scheduled(fixedRateString = "PT15S")
    public void heartbeat() {
        send(SseEmitter.event().comment("heartbeat"));
    }

    public int clientCount() {
        return emitters.size();
    }

    private void send(SseEmitter.SseEventBuilder event) {
        for (SseEmitter emitter : emitters) {
            try {
                emitter.send(event);
            } catch (IOException | IllegalStateException e) {
                log.debug("Dropping disconnected SSE client: {}", e.getMessage());
                emitters.remove(emitter);
                emitter.completeWithError(e);
            }
        }
    }
}
