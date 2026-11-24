package com.queuesystem.web;

import com.queuesystem.config.QueueProperties;
import com.queuesystem.domain.Ticket;
import com.queuesystem.service.TicketService;
import com.queuesystem.web.Dtos.IssueTicketRequest;
import com.queuesystem.web.Dtos.QueueView;
import com.queuesystem.web.Dtos.TicketView;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
public class TicketController {

    private final TicketService tickets;
    private final QueueProperties props;

    public TicketController(TicketService tickets, QueueProperties props) {
        this.tickets = tickets;
        this.props = props;
    }

    @GetMapping("/queues")
    public List<QueueView> queues() {
        Map<String, Long> sizes = tickets.queueSizes();
        return props.queues().stream()
                .map(q -> new QueueView(q, sizes.getOrDefault(q.code(), 0L)))
                .toList();
    }

    @PostMapping("/tickets")
    public ResponseEntity<TicketView> issue(@Valid @RequestBody IssueTicketRequest request) {
        Ticket ticket = tickets.issue(request.queue());
        return ResponseEntity.created(URI.create("/api/tickets/" + ticket.id())).body(view(ticket));
    }

    @GetMapping("/tickets/{id}")
    public TicketView get(@PathVariable String id) {
        return view(tickets.get(id));
    }

    @DeleteMapping("/tickets/{id}")
    public TicketView cancel(@PathVariable String id) {
        return view(tickets.cancel(id));
    }

    private TicketView view(Ticket ticket) {
        return new TicketView(ticket, tickets.ticketsAhead(ticket).orElse(null));
    }
}
