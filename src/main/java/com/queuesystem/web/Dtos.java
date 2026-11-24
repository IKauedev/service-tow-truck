package com.queuesystem.web;

import com.queuesystem.domain.Call;
import com.queuesystem.domain.Counter;
import com.queuesystem.domain.QueueDefinition;
import com.queuesystem.domain.Ticket;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Map;

/** Request and response bodies of the HTTP API. */
public final class Dtos {

    private Dtos() {}

    public record IssueTicketRequest(@NotBlank String queue) {}

    public record TicketView(Ticket ticket, Long ticketsAhead) {}

    public record SaveCounterRequest(
            @NotBlank @Size(max = 60) String name,
            @NotEmpty List<@NotBlank String> queues) {}

    public record CounterView(Counter counter, Ticket currentTicket) {}

    public record QueueView(QueueDefinition queue, long waiting) {}

    /** Snapshot of the display board, sent on connect and from {@code GET /api/display}. */
    public record DisplaySnapshot(List<Call> latestCalls, Map<String, Long> queueSizes) {}

    /** Validates path ids of counters: letters, digits, dash and underscore. */
    public static final String COUNTER_ID = "[A-Za-z0-9_-]{1,40}";
}
