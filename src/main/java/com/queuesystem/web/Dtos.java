package com.queuesystem.web;

import com.queuesystem.domain.Counter;
import com.queuesystem.domain.QueueDefinition;
import com.queuesystem.domain.QueueWeight;
import com.queuesystem.domain.Role;
import com.queuesystem.domain.SelectionStrategy;
import com.queuesystem.domain.Ticket;
import com.queuesystem.domain.User;
import com.queuesystem.service.TicketService.TicketView;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Set;

/** Request and response bodies of the HTTP API. */
public final class Dtos {

    private Dtos() {}

    // auth
    public record LoginRequest(@NotBlank String username, @NotBlank String password) {}

    public record MeView(boolean authenticated, String username, String displayName, Role role, Set<String> locations) {
        static MeView anonymous() {
            return new MeView(false, null, null, null, Set.of());
        }
    }

    // locations
    public record SaveLocationRequest(
            @NotBlank @Size(max = 80) String name,
            @NotBlank String zone,
            @NotEmpty List<@Valid QueueDefinition> queues) {}

    public record QueueView(QueueDefinition queue, long waiting, Long estimatedWaitSeconds) {}

    // tickets
    public record IssueTicketRequest(@NotBlank String queue) {}

    /** Returned only to whoever took the ticket: includes the tracking link. */
    public record IssuedTicket(Ticket ticket, Long ticketsAhead, Long estimatedWaitSeconds, String publicToken, String trackingUrl) {
        static IssuedTicket of(TicketView view, String trackingUrl) {
            return new IssuedTicket(view.ticket(), view.ticketsAhead(), view.estimatedWaitSeconds(),
                    view.ticket().publicToken(), trackingUrl);
        }
    }

    // counters
    public record SaveCounterRequest(
            @NotBlank @Size(max = 60) String name,
            @NotEmpty List<@Valid QueueWeight> queues,
            @NotNull SelectionStrategy strategy) {}

    public record CounterView(Counter counter, Ticket currentTicket, long transfersWaiting) {}

    /** Exactly one of the two. */
    public record TransferRequest(String toQueue, String toCounter) {}

    // users
    public record SaveUserRequest(
            @NotBlank @Size(max = 80) String displayName,
            @Size(min = 8, max = 100) String password,
            @NotNull Role role,
            Set<String> locations) {}

    public record UserView(String username, String displayName, Role role, Set<String> locations) {
        static UserView of(User user) {
            return new UserView(user.username(), user.displayName(), user.role(), user.locations());
        }
    }
}
