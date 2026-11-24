package com.queuesystem.domain;

import com.fasterxml.jackson.annotation.JsonIgnore;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;

/**
 * A ticket handed out to a customer. Immutable: every operation returns a new instance.
 *
 * @param id              unique inside the location, e.g. {@code 20261124-P007}
 * @param code            shown to the customer and on the display, e.g. {@code P007}
 * @param queue           queue the ticket is currently in (changes on transfer)
 * @param counterId       counter serving the ticket, or {@code null}
 * @param targetCounterId counter the ticket was transferred to and waits for, or {@code null}
 * @param callCount       times called (first call and every recall)
 * @param publicToken     secret for the customer's tracking page; never serialized to JSON
 */
public record Ticket(
        String id,
        String code,
        String locationId,
        String queue,
        TicketStatus status,
        Instant issuedAt,
        Instant calledAt,
        Instant startedAt,
        Instant finishedAt,
        String counterId,
        String targetCounterId,
        int callCount,
        int transferCount,
        @JsonIgnore String publicToken) {

    public static Ticket issued(String id, String code, String locationId, String queue, Instant at, String publicToken) {
        return new Ticket(id, code, locationId, queue, TicketStatus.WAITING, at, null, null, null, null, null, 0, 0, publicToken);
    }

    private Ticket moveTo(TicketStatus target) {
        if (!status.canMoveTo(target)) {
            throw new QueueException(ErrorCode.INVALID_TRANSITION,
                    "Ticket " + code + " cannot move from " + status + " to " + target,
                    Map.of("ticket", code, "from", status.name(), "to", target.name()));
        }
        return this;
    }

    public Ticket calledBy(String counter, Instant at) {
        moveTo(TicketStatus.CALLED);
        return new Ticket(id, code, locationId, queue, TicketStatus.CALLED, issuedAt, at, null, null,
                counter, null, callCount + 1, transferCount, publicToken);
    }

    public Ticket recalled(Instant at) {
        if (status != TicketStatus.CALLED) {
            throw new QueueException(ErrorCode.INVALID_TRANSITION,
                    "Only a CALLED ticket can be recalled (ticket " + code + " is " + status + ")",
                    Map.of("ticket", code, "from", status.name(), "to", TicketStatus.CALLED.name()));
        }
        return new Ticket(id, code, locationId, queue, status, issuedAt, at, startedAt, finishedAt,
                counterId, targetCounterId, callCount + 1, transferCount, publicToken);
    }

    public Ticket started(Instant at) {
        moveTo(TicketStatus.IN_SERVICE);
        return new Ticket(id, code, locationId, queue, TicketStatus.IN_SERVICE, issuedAt, calledAt, at, null,
                counterId, null, callCount, transferCount, publicToken);
    }

    public Ticket closed(TicketStatus finalStatus, Instant at) {
        if (!finalStatus.isFinal()) {
            throw new IllegalArgumentException(finalStatus + " is not a final status");
        }
        moveTo(finalStatus);
        return new Ticket(id, code, locationId, queue, finalStatus, issuedAt, calledAt, startedAt, at,
                counterId, targetCounterId, callCount, transferCount, publicToken);
    }

    /** Back to WAITING in {@code newQueue}; keeps its code and original issue time. */
    public Ticket transferredToQueue(String newQueue) {
        moveTo(TicketStatus.WAITING);
        return new Ticket(id, code, locationId, newQueue, TicketStatus.WAITING, issuedAt, calledAt, null, null,
                null, null, callCount, transferCount + 1, publicToken);
    }

    /** Back to WAITING in the private line of {@code counter}. */
    public Ticket transferredToCounter(String counter) {
        moveTo(TicketStatus.WAITING);
        return new Ticket(id, code, locationId, queue, TicketStatus.WAITING, issuedAt, calledAt, null, null,
                null, counter, callCount, transferCount + 1, publicToken);
    }

    /** Time from issue to first call. Only meaningful on the first call. */
    public Duration waitTime() {
        return calledAt == null ? Duration.ZERO : Duration.between(issuedAt, calledAt);
    }

    /** Time at the counter: from start (or call, if never started) to finish. */
    public Optional<Duration> serviceTime() {
        Instant begin = startedAt != null ? startedAt : calledAt;
        if (begin == null || finishedAt == null) {
            return Optional.empty();
        }
        return Optional.of(Duration.between(begin, finishedAt));
    }

    /** Formats the display code: prefix + zero-padded sequence (minimum 3 digits). */
    public static String formatCode(String prefix, long sequence) {
        if (sequence < 1) {
            throw new IllegalArgumentException("sequence must be positive");
        }
        return prefix + String.format("%03d", sequence);
    }
}
