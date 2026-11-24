package com.queuesystem.domain;

import java.time.Instant;
import java.util.Map;

/**
 * Event broadcast to every app instance (Redis pub/sub) and then to connected
 * clients (SSE and WebSocket) of the same location.
 *
 * @param ticket     ticket involved, or {@code null} for counter-only events
 * @param counter    counter involved, or {@code null}
 * @param queueSizes waiting tickets per queue right after the event
 */
public record QueueEvent(
        Type type, String locationId, Ticket ticket, Counter counter, Map<String, Long> queueSizes, Instant at) {

    public enum Type {
        TICKET_ISSUED,
        TICKET_CALLED,
        TICKET_RECALLED,
        SERVICE_STARTED,
        SERVICE_FINISHED,
        TICKET_NO_SHOW,
        TICKET_CANCELLED,
        TICKET_TRANSFERRED,
        COUNTER_PAUSED,
        COUNTER_RESUMED,
        COUNTER_UPDATED
    }
}
