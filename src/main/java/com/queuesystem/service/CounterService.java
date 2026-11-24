package com.queuesystem.service;

import com.queuesystem.config.QueueProperties;
import com.queuesystem.domain.Call;
import com.queuesystem.domain.Counter;
import com.queuesystem.domain.InvalidTransitionException;
import com.queuesystem.domain.NotFoundException;
import com.queuesystem.domain.QueueEvent;
import com.queuesystem.domain.Ticket;
import com.queuesystem.domain.TicketStatus;
import com.queuesystem.realtime.EventPublisher;
import com.queuesystem.redis.CounterLock;
import com.queuesystem.redis.CounterRepository;
import com.queuesystem.redis.DisplayBoard;
import com.queuesystem.redis.TicketRepository;
import com.queuesystem.redis.WaitingLine;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;

/** Everything a counter attendant does: call, recall, start, finish, mark no-show. */
@Service
public class CounterService {

    private final CounterRepository counters;
    private final TicketRepository tickets;
    private final WaitingLine waitingLine;
    private final DisplayBoard display;
    private final CounterLock lock;
    private final EventPublisher events;
    private final QueueProperties props;
    private final Clock clock;

    public CounterService(
            CounterRepository counters,
            TicketRepository tickets,
            WaitingLine waitingLine,
            DisplayBoard display,
            CounterLock lock,
            EventPublisher events,
            QueueProperties props,
            Clock clock) {
        this.counters = counters;
        this.tickets = tickets;
        this.waitingLine = waitingLine;
        this.display = display;
        this.lock = lock;
        this.events = events;
        this.props = props;
        this.clock = clock;
    }

    /** Creates or updates a counter. Keeps the ticket currently being served. */
    public Counter save(String id, String name, List<String> queues) {
        List<String> normalized = queues.stream()
                .map(code -> props.find(code)
                        .orElseThrow(() -> new NotFoundException("Unknown queue: " + code))
                        .code())
                .distinct()
                .toList();
        String current = counters.findById(id).map(Counter::currentTicketId).orElse(null);
        Counter counter = new Counter(id, name, normalized, current);
        counters.save(counter);
        return counter;
    }

    public List<Counter> list() {
        return counters.findAll();
    }

    public Counter get(String id) {
        return counters.findById(id).orElseThrow(() -> new NotFoundException("Unknown counter: " + id));
    }

    public void delete(String id) {
        Counter counter = get(id);
        if (currentTicket(counter).map(t -> t.status().isActiveAtCounter()).orElse(false)) {
            throw new InvalidTransitionException("Finish the current ticket before removing counter " + id);
        }
        counters.delete(id);
    }

    public Optional<Ticket> currentTicket(Counter counter) {
        return Optional.ofNullable(counter.currentTicketId()).flatMap(tickets::findById);
    }

    /**
     * Calls the next ticket: the oldest one of the first non-empty queue in the
     * counter's priority order. Returns empty when nobody is waiting.
     */
    public Optional<Ticket> callNext(String counterId) {
        return lock.withLock(counterId, () -> {
            Counter counter = get(counterId);
            currentTicket(counter).filter(t -> t.status().isActiveAtCounter()).ifPresent(t -> {
                throw new InvalidTransitionException(
                        "Counter " + counter.name() + " is still serving " + t.code() + "; finish it or mark it as no-show first");
            });

            Optional<String> nextId = waitingLine.popNext(counter.queues());
            if (nextId.isEmpty()) {
                return Optional.<Ticket>empty();
            }
            Instant now = clock.instant();
            Ticket ticket = tickets.findById(nextId.get())
                    .orElseThrow(() -> new IllegalStateException("Ticket " + nextId.get() + " was in line but has no data"))
                    .calledBy(counter.id(), now);
            tickets.save(ticket);
            Counter updated = counter.withCurrentTicket(ticket.id());
            counters.save(updated);
            display.push(new Call(ticket.code(), ticket.queue(), counter.id(), counter.name(), now, false));
            publish(QueueEvent.Type.TICKET_CALLED, ticket, updated, now);
            return Optional.of(ticket);
        });
    }

    public Ticket recall(String counterId) {
        return lock.withLock(counterId, () -> {
            Counter counter = get(counterId);
            Instant now = clock.instant();
            Ticket ticket = requireCurrent(counter).recalled(now);
            tickets.save(ticket);
            display.push(new Call(ticket.code(), ticket.queue(), counter.id(), counter.name(), now, true));
            publish(QueueEvent.Type.TICKET_RECALLED, ticket, counter, now);
            return ticket;
        });
    }

    public Ticket start(String counterId) {
        return lock.withLock(counterId, () -> {
            Counter counter = get(counterId);
            Ticket ticket = requireCurrent(counter).withStatus(TicketStatus.IN_SERVICE);
            tickets.save(ticket);
            publish(QueueEvent.Type.SERVICE_STARTED, ticket, counter, clock.instant());
            return ticket;
        });
    }

    public Ticket finish(String counterId) {
        return close(counterId, TicketStatus.FINISHED, QueueEvent.Type.SERVICE_FINISHED);
    }

    public Ticket noShow(String counterId) {
        return close(counterId, TicketStatus.NO_SHOW, QueueEvent.Type.TICKET_NO_SHOW);
    }

    private Ticket close(String counterId, TicketStatus finalStatus, QueueEvent.Type eventType) {
        return lock.withLock(counterId, () -> {
            Counter counter = get(counterId);
            Instant now = clock.instant();
            Ticket ticket = requireCurrent(counter).closed(finalStatus, now);
            tickets.save(ticket);
            Counter freed = counter.withCurrentTicket(null);
            counters.save(freed);
            publish(eventType, ticket, freed, now);
            return ticket;
        });
    }

    private Ticket requireCurrent(Counter counter) {
        return currentTicket(counter)
                .filter(t -> t.status().isActiveAtCounter())
                .orElseThrow(() -> new InvalidTransitionException("Counter " + counter.name() + " has no ticket at the moment"));
    }

    private void publish(QueueEvent.Type type, Ticket ticket, Counter counter, Instant at) {
        events.publish(new QueueEvent(type, ticket, counter, waitingLine.sizes(props.codes()), at));
    }
}
