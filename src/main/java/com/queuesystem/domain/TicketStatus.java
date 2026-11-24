package com.queuesystem.domain;

import java.util.EnumSet;
import java.util.Set;

/**
 * Lifecycle of a ticket.
 *
 * <pre>
 * WAITING ──call──► CALLED ──start──► IN_SERVICE ──finish──► FINISHED
 *    │                 │  └──────────────finish──────────────────▲
 *    │                 └──no-show──► NO_SHOW
 *    └──cancel──► CANCELLED
 * </pre>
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
            case CALLED -> EnumSet.of(IN_SERVICE, FINISHED, NO_SHOW);
            case IN_SERVICE -> EnumSet.of(FINISHED);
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
}
