package com.queuesystem.domain;

import java.util.List;

/**
 * A service counter (desk, window, room) in a location.
 *
 * @param queues          queues served, in priority order, with weights
 * @param currentTicketId ticket currently at the counter, or {@code null}
 */
public record Counter(
        String locationId,
        String id,
        String name,
        List<QueueWeight> queues,
        SelectionStrategy strategy,
        CounterStatus status,
        String currentTicketId) {

    public static final String ID_PATTERN = "[A-Za-z0-9_-]{1,40}";

    public Counter {
        queues = List.copyOf(queues);
    }

    public List<String> queueCodes() {
        return queues.stream().map(QueueWeight::queue).toList();
    }

    public boolean serves(String queue) {
        return queueCodes().contains(queue);
    }

    public Counter withCurrentTicket(String ticketId) {
        return new Counter(locationId, id, name, queues, strategy, status, ticketId);
    }

    public Counter withStatus(CounterStatus newStatus) {
        return new Counter(locationId, id, name, queues, strategy, newStatus, currentTicketId);
    }
}
