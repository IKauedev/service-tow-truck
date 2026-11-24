package com.queuesystem.domain;

import java.util.List;

/**
 * A service counter (desk, window, room).
 *
 * @param queues          queues this counter serves, in priority order
 * @param currentTicketId ticket currently at the counter, or {@code null}
 */
public record Counter(String id, String name, List<String> queues, String currentTicketId) {

    public Counter {
        queues = List.copyOf(queues);
    }

    public Counter withCurrentTicket(String ticketId) {
        return new Counter(id, name, queues, ticketId);
    }
}
