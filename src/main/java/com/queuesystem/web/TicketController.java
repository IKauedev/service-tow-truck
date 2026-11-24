package com.queuesystem.web;

import com.queuesystem.domain.Ticket;
import com.queuesystem.service.TicketService;
import com.queuesystem.service.TicketService.TicketView;
import com.queuesystem.web.Dtos.IssueTicketRequest;
import com.queuesystem.web.Dtos.IssuedTicket;
import jakarta.validation.Valid;
import java.net.URI;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/locations/{locationId}/tickets")
public class TicketController {

    private final TicketService tickets;
    private final TrackingLinks links;

    public TicketController(TicketService tickets, TrackingLinks links) {
        this.tickets = tickets;
        this.links = links;
    }

    /** Public (kiosk). The response carries the customer's private tracking link. */
    @PostMapping
    public ResponseEntity<IssuedTicket> issue(@PathVariable String locationId, @Valid @RequestBody IssueTicketRequest request) {
        Ticket ticket = tickets.issue(locationId, request.queue());
        return ResponseEntity.created(URI.create("/api/locations/" + locationId + "/tickets/" + ticket.id()))
                .body(IssuedTicket.of(tickets.view(ticket), links.trackingUrl(ticket.publicToken())));
    }

    @PreAuthorize("@locationAccess.canWork(authentication, #locationId)")
    @GetMapping("/{id}")
    public TicketView get(@PathVariable String locationId, @PathVariable String id) {
        return tickets.view(tickets.get(locationId, id));
    }

    @PreAuthorize("@locationAccess.canWork(authentication, #locationId)")
    @DeleteMapping("/{id}")
    public TicketView cancel(@PathVariable String locationId, @PathVariable String id) {
        return tickets.view(tickets.cancel(locationId, id));
    }
}
