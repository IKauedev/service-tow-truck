package com.queuesystem.service;

import com.queuesystem.domain.Call;
import com.queuesystem.domain.Counter;
import com.queuesystem.domain.CounterStatus;
import com.queuesystem.domain.ErrorCode;
import com.queuesystem.domain.Location;
import com.queuesystem.domain.QueueEvent;
import com.queuesystem.domain.QueueException;
import com.queuesystem.domain.QueueWeight;
import com.queuesystem.domain.SelectionStrategy;
import com.queuesystem.domain.Ticket;
import com.queuesystem.domain.TicketStatus;
import com.queuesystem.redis.CounterLock;
import com.queuesystem.redis.CounterRepository;
import com.queuesystem.redis.DisplayBoard;
import com.queuesystem.redis.TicketRepository;
import com.queuesystem.redis.WaitingLine;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.springframework.stereotype.Service;

/** Everything done at a counter: call, recall, start, finish, no-show, transfer, pause. */
@Service
public class CounterService {

    private final CounterRepository counters;
    private final TicketRepository tickets;
    private final WaitingLine waitingLine;
    private final DisplayBoard display;
    private final CounterLock lock;
    private final LocationService locations;
    private final StatsService stats;
    private final EventPublisher events;
    private final Clock clock;

    public CounterService(
            CounterRepository counters,
            TicketRepository tickets,
            WaitingLine waitingLine,
            DisplayBoard display,
            CounterLock lock,
            LocationService locations,
            StatsService stats,
            EventPublisher events,
            Clock clock) {
        this.counters = counters;
        this.tickets = tickets;
        this.waitingLine = waitingLine;
        this.display = display;
        this.lock = lock;
        this.locations = locations;
        this.stats = stats;
        this.events = events;
        this.clock = clock;
    }

    // ---------------------------------------------------------------- management

    /** Creates or updates a counter. Keeps its status and the ticket being served. */
    public Counter save(String locationId, String id, String name, List<QueueWeight> queues, SelectionStrategy strategy) {
        Location location = locations.get(locationId);
        Set<String> seen = new HashSet<>();
        List<QueueWeight> normalized = new ArrayList<>();
        for (QueueWeight q : queues) {
            String code = location.requireQueue(q.queue()).code();
            if (seen.add(code)) {
                normalized.add(new QueueWeight(code, q.weight()));
            }
        }
        Optional<Counter> existing = counters.findById(locationId, id);
        Counter counter = new Counter(locationId, id, name, normalized, strategy,
                existing.map(Counter::status).orElse(CounterStatus.OPEN),
                existing.map(Counter::currentTicketId).orElse(null));
        counters.save(counter);
        counters.resetRoundRobin(locationId, id);
        events.publish(QueueEvent.Type.COUNTER_UPDATED, location, null, counter, clock.instant());
        return counter;
    }

    public List<Counter> list(String locationId) {
        locations.get(locationId);
        return counters.findAll(locationId);
    }

    public Counter get(String locationId, String id) {
        return counters.findById(locationId, id)
                .orElseThrow(() -> QueueException.notFound(ErrorCode.COUNTER_NOT_FOUND, id));
    }

    public Optional<Ticket> currentTicket(Counter counter) {
        return Optional.ofNullable(counter.currentTicketId()).flatMap(id -> tickets.findById(counter.locationId(), id));
    }

    /** Tickets transferred to this counter that are still waiting. */
    public long transfersWaiting(Counter counter) {
        return waitingLine.sizeForCounter(counter.locationId(), counter.id());
    }

    public void delete(String locationId, String id) {
        lock.withLock(locationId, id, () -> {
            Counter counter = get(locationId, id);
            ensureIdle(counter);
            if (transfersWaiting(counter) > 0) {
                throw new QueueException(ErrorCode.COUNTER_HAS_TRANSFERS,
                        "Counter " + counter.name() + " has transferred tickets waiting", Map.of("counter", counter.name()));
            }
            counters.delete(locationId, id);
            return null;
        });
    }

    // ---------------------------------------------------------------- pause

    public Counter pause(String locationId, String id) {
        return setStatus(locationId, id, CounterStatus.PAUSED, QueueEvent.Type.COUNTER_PAUSED);
    }

    public Counter resume(String locationId, String id) {
        return setStatus(locationId, id, CounterStatus.OPEN, QueueEvent.Type.COUNTER_RESUMED);
    }

    private Counter setStatus(String locationId, String id, CounterStatus status, QueueEvent.Type eventType) {
        return lock.withLock(locationId, id, () -> {
            Counter counter = get(locationId, id);
            if (status == CounterStatus.PAUSED) {
                ensureIdle(counter);
            }
            Counter updated = counter.withStatus(status);
            counters.save(updated);
            events.publish(eventType, locations.get(locationId), null, updated, clock.instant());
            return updated;
        });
    }

    // ---------------------------------------------------------------- service flow

    /**
     * Calls the next ticket: first the tickets transferred to this counter, then the
     * counter's queues using its {@link SelectionStrategy}. Empty when nobody is waiting.
     */
    public Optional<Ticket> callNext(String locationId, String counterId) {
        return lock.withLock(locationId, counterId, () -> {
            Counter counter = get(locationId, counterId);
            if (counter.status() == CounterStatus.PAUSED) {
                throw new QueueException(ErrorCode.COUNTER_PAUSED,
                        "Counter " + counter.name() + " is paused", Map.of("counter", counter.name()));
            }
            ensureIdle(counter);

            Optional<String> nextId = waitingLine.popNext(counter);
            if (nextId.isEmpty()) {
                return Optional.<Ticket>empty();
            }
            Location location = locations.get(locationId);
            Instant now = clock.instant();
            Ticket ticket = tickets.findById(locationId, nextId.get())
                    .orElseThrow(() -> new IllegalStateException("Ticket " + nextId.get() + " was in line but has no data"))
                    .calledBy(counter.id(), now);
            tickets.save(ticket);
            Counter updated = counter.withCurrentTicket(ticket.id());
            counters.save(updated);
            display.push(locationId, new Call(ticket.code(), ticket.queue(), counter.id(), counter.name(), now, false));
            stats.ticketCalled(location, ticket);
            events.publish(QueueEvent.Type.TICKET_CALLED, location, ticket, updated, now);
            return Optional.of(ticket);
        });
    }

    public Ticket recall(String locationId, String counterId) {
        return lock.withLock(locationId, counterId, () -> {
            Counter counter = get(locationId, counterId);
            Instant now = clock.instant();
            Ticket ticket = requireCurrent(counter).recalled(now);
            tickets.save(ticket);
            display.push(locationId, new Call(ticket.code(), ticket.queue(), counter.id(), counter.name(), now, true));
            events.publish(QueueEvent.Type.TICKET_RECALLED, locations.get(locationId), ticket, counter, now);
            return ticket;
        });
    }

    public Ticket start(String locationId, String counterId) {
        return lock.withLock(locationId, counterId, () -> {
            Counter counter = get(locationId, counterId);
            Instant now = clock.instant();
            Ticket ticket = requireCurrent(counter).started(now);
            tickets.save(ticket);
            events.publish(QueueEvent.Type.SERVICE_STARTED, locations.get(locationId), ticket, counter, now);
            return ticket;
        });
    }

    public Ticket finish(String locationId, String counterId) {
        return close(locationId, counterId, TicketStatus.FINISHED, QueueEvent.Type.SERVICE_FINISHED);
    }

    public Ticket noShow(String locationId, String counterId) {
        return close(locationId, counterId, TicketStatus.NO_SHOW, QueueEvent.Type.TICKET_NO_SHOW);
    }

    private Ticket close(String locationId, String counterId, TicketStatus finalStatus, QueueEvent.Type eventType) {
        return lock.withLock(locationId, counterId, () -> {
            Counter counter = get(locationId, counterId);
            Instant now = clock.instant();
            Ticket ticket = requireCurrent(counter).closed(finalStatus, now);
            tickets.save(ticket);
            Counter freed = counter.withCurrentTicket(null);
            counters.save(freed);
            Location location = locations.get(locationId);
            stats.ticketClosed(location, ticket);
            events.publish(eventType, location, ticket, freed, now);
            return ticket;
        });
    }

    // ---------------------------------------------------------------- transfer

    /**
     * Sends the current ticket back to waiting, either in another queue or in the
     * private line of another counter (exactly one of them must be given). The ticket
     * keeps its code and its original issue time, so it does not go to the end of the line.
     */
    public Ticket transfer(String locationId, String counterId, String toQueue, String toCounter) {
        if ((toQueue == null) == (toCounter == null)) {
            throw new QueueException(ErrorCode.INVALID_TRANSFER, "Give either a target queue or a target counter");
        }
        return lock.withLock(locationId, counterId, () -> {
            Location location = locations.get(locationId);
            Counter counter = get(locationId, counterId);
            Ticket current = requireCurrent(counter);
            Ticket moved;
            if (toQueue != null) {
                moved = current.transferredToQueue(location.requireQueue(toQueue).code());
            } else {
                if (toCounter.equals(counterId)) {
                    throw new QueueException(ErrorCode.INVALID_TRANSFER, "Cannot transfer a ticket to the same counter");
                }
                moved = current.transferredToCounter(get(locationId, toCounter).id());
            }
            tickets.save(moved);
            waitingLine.add(moved);
            Counter freed = counter.withCurrentTicket(null);
            counters.save(freed);
            stats.ticketTransferred(location, current.queue());
            events.publish(QueueEvent.Type.TICKET_TRANSFERRED, location, moved, freed, clock.instant());
            return moved;
        });
    }

    // ---------------------------------------------------------------- helpers

    private void ensureIdle(Counter counter) {
        currentTicket(counter).filter(t -> t.status().isActiveAtCounter()).ifPresent(t -> {
            throw new QueueException(ErrorCode.COUNTER_SERVING,
                    "Counter " + counter.name() + " is still serving " + t.code(),
                    Map.of("counter", counter.name(), "ticket", t.code()));
        });
    }

    private Ticket requireCurrent(Counter counter) {
        return currentTicket(counter)
                .filter(t -> t.status().isActiveAtCounter())
                .orElseThrow(() -> new QueueException(ErrorCode.COUNTER_IDLE,
                        "Counter " + counter.name() + " has no ticket at the moment", Map.of("counter", counter.name())));
    }
}
