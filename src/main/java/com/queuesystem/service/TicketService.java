package com.queuesystem.service;

import com.queuesystem.domain.ErrorCode;
import com.queuesystem.domain.Location;
import com.queuesystem.domain.QueueDefinition;
import com.queuesystem.domain.QueueEvent;
import com.queuesystem.domain.QueueException;
import com.queuesystem.domain.Ticket;
import com.queuesystem.domain.TicketStatus;
import com.queuesystem.redis.CounterRepository;
import com.queuesystem.redis.RedisKeys;
import com.queuesystem.redis.TicketRepository;
import com.queuesystem.redis.WaitingLine;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Base64;
import java.util.Map;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

/** Issuing, looking up and cancelling tickets (kiosk and customer side). */
@Service
public class TicketService {

    private static final Duration SEQUENCE_TTL = Duration.ofDays(2);
    private static final SecureRandom RANDOM = new SecureRandom();

    private final StringRedisTemplate redis;
    private final TicketRepository tickets;
    private final CounterRepository counters;
    private final WaitingLine waitingLine;
    private final LocationService locations;
    private final WaitTimeService waitTimes;
    private final StatsService stats;
    private final EventPublisher events;
    private final Clock clock;

    public TicketService(
            StringRedisTemplate redis,
            TicketRepository tickets,
            CounterRepository counters,
            WaitingLine waitingLine,
            LocationService locations,
            WaitTimeService waitTimes,
            StatsService stats,
            EventPublisher events,
            Clock clock) {
        this.redis = redis;
        this.tickets = tickets;
        this.counters = counters;
        this.waitingLine = waitingLine;
        this.locations = locations;
        this.waitTimes = waitTimes;
        this.stats = stats;
        this.events = events;
        this.clock = clock;
    }

    /**
     * What a client sees about a ticket.
     *
     * @param ticketsAhead         tickets before it in its line, or null when not waiting
     * @param estimatedWaitSeconds null when not waiting or no counter is open
     * @param counterName          name of the counter serving it, when called
     */
    public record TicketView(Ticket ticket, Long ticketsAhead, Long estimatedWaitSeconds, String counterName) {}

    public Ticket issue(String locationId, String queueCode) {
        Location location = locations.get(locationId);
        QueueDefinition queue = location.requireQueue(queueCode);
        Instant now = clock.instant();
        LocalDate today = LocalDate.ofInstant(now, location.zone());

        String sequenceKey = RedisKeys.sequence(location.id(), queue.code(), today);
        Long sequence = redis.opsForValue().increment(sequenceKey);
        redis.expire(sequenceKey, SEQUENCE_TTL);

        String code = Ticket.formatCode(queue.code(), sequence);
        Ticket ticket = Ticket.issued(RedisKeys.day(today) + "-" + code, code, location.id(), queue.code(), now, newToken());
        tickets.save(ticket);
        waitingLine.add(ticket);
        stats.ticketIssued(location, ticket);
        events.publish(QueueEvent.Type.TICKET_ISSUED, location, ticket, null, now);
        return ticket;
    }

    public Ticket get(String locationId, String id) {
        return tickets.findById(locationId, id)
                .orElseThrow(() -> QueueException.notFound(ErrorCode.TICKET_NOT_FOUND, id));
    }

    public Ticket getByToken(String token) {
        return tickets.findByPublicToken(token)
                .orElseThrow(() -> QueueException.notFound(ErrorCode.TICKET_NOT_FOUND, "token"));
    }

    public TicketView view(Ticket ticket) {
        Long ahead = ticket.status() == TicketStatus.WAITING ? waitingLine.position(ticket).orElse(null) : null;
        Long estimate = ahead == null ? null : waitTimes.estimate(ticket, ahead).map(Duration::toSeconds).orElse(null);
        String counterName = ticket.counterId() == null ? null
                : counters.findById(ticket.locationId(), ticket.counterId()).map(c -> c.name()).orElse(null);
        return new TicketView(ticket, ahead, estimate, counterName);
    }

    public Ticket cancel(String locationId, String id) {
        return cancel(get(locationId, id));
    }

    public Ticket cancelByToken(String token) {
        return cancel(getByToken(token));
    }

    private Ticket cancel(Ticket ticket) {
        if (!waitingLine.remove(ticket)) {
            throw new QueueException(ErrorCode.TICKET_NOT_WAITING,
                    "Ticket " + ticket.code() + " is not waiting anymore", Map.of("ticket", ticket.code()));
        }
        Location location = locations.get(ticket.locationId());
        Instant now = clock.instant();
        Ticket cancelled = ticket.closed(TicketStatus.CANCELLED, now);
        tickets.save(cancelled);
        stats.ticketClosed(location, cancelled);
        events.publish(QueueEvent.Type.TICKET_CANCELLED, location, cancelled, null, now);
        return cancelled;
    }

    private static String newToken() {
        byte[] bytes = new byte[18];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
