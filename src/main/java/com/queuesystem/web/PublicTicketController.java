package com.queuesystem.web;

import com.queuesystem.service.TicketService;
import com.queuesystem.service.TicketService.TicketView;
import java.time.Duration;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Customer side, identified only by the ticket's secret token (from the QR code). The
 * token never appears in events, so other people cannot cancel someone else's ticket.
 */
@RestController
@RequestMapping("/api/public/tickets/{token}")
public class PublicTicketController {

    private final TicketService tickets;
    private final TrackingLinks links;

    public PublicTicketController(TicketService tickets, TrackingLinks links) {
        this.tickets = tickets;
        this.links = links;
    }

    @GetMapping
    public TicketView get(@PathVariable String token) {
        return tickets.view(tickets.getByToken(token));
    }

    @DeleteMapping
    public TicketView cancel(@PathVariable String token) {
        return tickets.view(tickets.cancelByToken(token));
    }

    @GetMapping(value = "/qr", produces = MediaType.IMAGE_PNG_VALUE)
    public ResponseEntity<byte[]> qr(@PathVariable String token) {
        tickets.getByToken(token); // 404 for unknown tokens
        return ResponseEntity.ok()
                .cacheControl(CacheControl.maxAge(Duration.ofHours(1)).cachePrivate())
                .body(links.qrPng(links.trackingUrl(token), 240));
    }
}
