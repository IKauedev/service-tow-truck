package com.queuesystem.service;

import com.queuesystem.config.QueueProperties;
import com.queuesystem.domain.InvalidTransitionException;
import com.queuesystem.domain.NotFoundException;
import com.queuesystem.domain.QueueDefinition;
import com.queuesystem.domain.QueueEvent;
import com.queuesystem.domain.Ticket;
import com.queuesystem.domain.TicketStatus;
import com.queuesystem.realtime.EventPublisher;
import com.queuesystem.redis.RedisKeys;
import com.queuesystem.redis.TicketRepository;
import com.queuesystem.redis.WaitingLine;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Map;
import java.util.Optional;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

/** Issuing, looking up and cancelling tickets (kiosk side). */
@Service
public class TicketService {

    private static final Duration SEQUENCE_TTL = Duration.ofDays(2);

    private final StringRedisTemplate redis;
    private final TicketRepository tickets;
    private final WaitingLine waitingLine;
    private final EventPublisher events;
    private final QueueProperties props;
    private final Clock clock;

    public TicketService(
            StringRedisTemplate redis,
            TicketRepository tickets,
            WaitingLine waitingLine,
            EventPublisher events,
            QueueProperties props,
            Clock clock) {
        this.redis = redis;
        this.tickets = tickets;
        this.waitingLine = waitingLine;
        this.events = events;
        this.props = props;
        this.clock = clock;
    }

    public Ticket issue(String queueCode) {
        QueueDefinition queue = props.find(queueCode)
                .orElseThrow(() -> new NotFoundException("Unknown queue: " + queueCode));
        Instant now = clock.instant();
        LocalDate today = LocalDate.ofInstant(now, props.zone());

        String sequenceKey = RedisKeys.sequence(queue.code(), today);
        Long sequence = redis.opsForValue().increment(sequenceKey);
        redis.expire(sequenceKey, SEQUENCE_TTL);

        String code = Ticket.formatCode(queue.code(), sequence);
        Ticket ticket = new Ticket(
                RedisKeys.dayPrefix(today) + "-" + code,
                code, queue.code(), TicketStatus.WAITING, now, null, null, null, 0);

        tickets.save(ticket);
        waitingLine.add(queue.code(), ticket.id(), now);
        publish(QueueEvent.Type.TICKET_ISSUED, ticket, now);
        return ticket;
    }

    public Ticket get(String id) {
        return tickets.findById(id).orElseThrow(() -> new NotFoundException("Unknown ticket: " + id));
    }

    /** How many tickets are ahead of this one, or empty when it is no longer waiting. */
    public Optional<Long> ticketsAhead(Ticket ticket) {
        if (ticket.status() != TicketStatus.WAITING) {
            return Optional.empty();
        }
        return waitingLine.position(ticket.queue(), ticket.id());
    }

    public Ticket cancel(String id) {
        Ticket ticket = get(id);
        if (!waitingLine.remove(ticket.queue(), ticket.id())) {
            throw new InvalidTransitionException("Ticket " + ticket.code() + " is not waiting anymore");
        }
        Instant now = clock.instant();
        Ticket cancelled = ticket.closed(TicketStatus.CANCELLED, now);
        tickets.save(cancelled);
        publish(QueueEvent.Type.TICKET_CANCELLED, cancelled, now);
        return cancelled;
    }

    public Map<String, Long> queueSizes() {
        return waitingLine.sizes(props.codes());
    }

    private void publish(QueueEvent.Type type, Ticket ticket, Instant at) {
        events.publish(new QueueEvent(type, ticket, null, queueSizes(), at));
    }
}
