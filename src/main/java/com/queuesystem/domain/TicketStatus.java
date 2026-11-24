package com.queuesystem.domain;

import java.util.EnumSet;
import java.util.Set;

/**
 * Lifecycle of a ticket.
 *
 * <pre>
 *            ┌──────────── transfer ◄──────────────┐
 *            ▼                                     │
 * WAITING ──call──► CALLED ──start──► IN_SERVICE ──finish──► FINISHED
 *    │                 ├──────────────finish──────────────────▲
 *    │                 └──no-show──► NO_SHOW
 *    └──cancel──► CANCELLED
 * </pre>
 *
 * A transfer (from CALLED or IN_SERVICE) puts the ticket back to WAITING in another
 * queue, or in the private line of another counter.
 */
public enum TicketStatus {
    WAITING,
    CALLED,
    IN_SERVICE,
    FINISHED,
    NO_SHOW,
    CANCELLED;

    public Set<TicketStatus> nextAllowed() {
        return switch (this) {
            case WAITING -> EnumSet.of(CALLED, CANCELLED);
            case CALLED -> EnumSet.of(IN_SERVICE, FINISHED, NO_SHOW, WAITING);
            case IN_SERVICE -> EnumSet.of(FINISHED, WAITING);
            case FINISHED, NO_SHOW, CANCELLED -> EnumSet.noneOf(TicketStatus.class);
        };
    }

    public boolean canMoveTo(TicketStatus target) {
        return nextAllowed().contains(target);
    }

    /** A ticket that still occupies a counter. */
    public boolean isActiveAtCounter() {
        return this == CALLED || this == IN_SERVICE;
    }

    public boolean isFinal() {
        return nextAllowed().isEmpty();
    }
}
