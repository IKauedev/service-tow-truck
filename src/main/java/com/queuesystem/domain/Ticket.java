package com.queuesystem.domain;

import java.time.Instant;

/**
 * A ticket handed out to a customer.
 *
 * @param id         unique id, e.g. {@code 20261124-P007}
 * @param code       code shown to the customer and on the display, e.g. {@code P007}
 * @param queue      code of the queue (service) the ticket belongs to
 * @param counterId  counter currently serving the ticket, or {@code null}
 * @param callCount  how many times the ticket was called (1 on first call, +1 on each recall)
 */
public record Ticket(
        String id,
        String code,
        String queue,
        TicketStatus status,
        Instant issuedAt,
        Instant calledAt,
        Instant finishedAt,
        String counterId,
        int callCount) {

    public Ticket withStatus(TicketStatus newStatus) {
        if (!status.canMoveTo(newStatus)) {
            throw new InvalidTransitionException(
                    "Ticket " + code + " cannot move from " + status + " to " + newStatus);
        }
        return new Ticket(id, code, queue, newStatus, issuedAt, calledAt, finishedAt, counterId, callCount);
    }

    public Ticket calledBy(String counter, Instant at) {
        Ticket moved = withStatus(TicketStatus.CALLED);
        return new Ticket(id, code, queue, moved.status(), issuedAt, at, null, counter, callCount + 1);
    }

    public Ticket recalled(Instant at) {
        if (status != TicketStatus.CALLED) {
            throw new InvalidTransitionException("Only a CALLED ticket can be recalled (ticket " + code + " is " + status + ")");
        }
        return new Ticket(id, code, queue, status, issuedAt, at, finishedAt, counterId, callCount + 1);
    }

    public Ticket closed(TicketStatus finalStatus, Instant at) {
        Ticket moved = withStatus(finalStatus);
        return new Ticket(id, code, queue, moved.status(), issuedAt, calledAt, at, counterId, callCount);
    }

    /** Formats the display code: prefix + zero-padded sequence (minimum 3 digits). */
    public static String formatCode(String prefix, long sequence) {
        if (sequence < 1) {
            throw new IllegalArgumentException("sequence must be positive");
        }
        return prefix + String.format("%03d", sequence);
    }
}
