package com.queuesystem.domain;

import java.time.Instant;
import java.util.Map;

/**
 * Event broadcast to every app instance (via Redis pub/sub) and then to the
 * connected browsers (via SSE).
 *
 * @param queueSizes number of waiting tickets per queue right after the event
 */
public record QueueEvent(Type type, Ticket ticket, Counter counter, Map<String, Long> queueSizes, Instant at) {

    public enum Type {
        TICKET_ISSUED,
        TICKET_CALLED,
        TICKET_RECALLED,
        SERVICE_STARTED,
        SERVICE_FINISHED,
        TICKET_NO_SHOW,
        TICKET_CANCELLED
    }
}
