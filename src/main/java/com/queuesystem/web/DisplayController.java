package com.queuesystem.web;

import com.queuesystem.realtime.SseBroadcaster;
import com.queuesystem.service.DisplayService;
import com.queuesystem.service.DisplayService.DisplaySnapshot;
import java.io.IOException;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@RestController
@RequestMapping("/api/locations/{locationId}/display")
public class DisplayController {

    private final DisplayService display;
    private final SseBroadcaster broadcaster;

    public DisplayController(DisplayService display, SseBroadcaster broadcaster) {
        this.display = display;
        this.broadcaster = broadcaster;
    }

    @GetMapping
    public DisplaySnapshot snapshot(@PathVariable String locationId) {
        return display.snapshot(locationId);
    }

    /**
     * Server-Sent Events: first {@code SNAPSHOT}, then every event of the location as
     * it happens. Browsers reconnect on their own. For a WebSocket, use {@code /ws?location=}.
     */
    @GetMapping(path = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream(@PathVariable String locationId) {
        DisplaySnapshot snapshot = display.snapshot(locationId); // 404 before opening the stream
        return broadcaster.connect(locationId, emitter -> {
            try {
                emitter.send(SseEmitter.event().name("SNAPSHOT").reconnectTime(3000)
                        .data(snapshot, MediaType.APPLICATION_JSON));
            } catch (IOException e) {
                emitter.completeWithError(e);
            }
        });
    }
}
