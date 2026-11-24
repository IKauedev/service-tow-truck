package com.queuesystem.web;

import com.queuesystem.realtime.SseBroadcaster;
import com.queuesystem.redis.DisplayBoard;
import com.queuesystem.service.TicketService;
import com.queuesystem.web.Dtos.DisplaySnapshot;
import java.io.IOException;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@RestController
@RequestMapping("/api/display")
public class DisplayController {

    private final DisplayBoard display;
    private final TicketService tickets;
    private final SseBroadcaster broadcaster;

    public DisplayController(DisplayBoard display, TicketService tickets, SseBroadcaster broadcaster) {
        this.display = display;
        this.tickets = tickets;
        this.broadcaster = broadcaster;
    }

    @GetMapping
    public DisplaySnapshot snapshot() {
        return new DisplaySnapshot(display.latest(), tickets.queueSizes());
    }

    /**
     * Live stream (Server-Sent Events). The first event is {@code SNAPSHOT} with the
     * current state; after that every {@code QueueEvent} is pushed as it happens.
     * Browsers reconnect on their own when the connection drops.
     */
    @GetMapping(path = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream() {
        return broadcaster.connect(emitter -> {
            try {
                emitter.send(SseEmitter.event()
                        .name("SNAPSHOT")
                        .reconnectTime(3000)
                        .data(snapshot(), MediaType.APPLICATION_JSON));
            } catch (IOException e) {
                emitter.completeWithError(e);
            }
        });
    }
}
