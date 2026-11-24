package com.queuesystem.service;

import com.queuesystem.domain.Counter;
import com.queuesystem.domain.CounterStatus;
import com.queuesystem.domain.Location;
import com.queuesystem.domain.QueueDefinition;
import com.queuesystem.domain.Ticket;
import com.queuesystem.domain.TicketStatus;
import com.queuesystem.redis.CounterRepository;
import com.queuesystem.redis.StatsRepository;
import com.queuesystem.redis.StatsRepository.Metric;
import com.queuesystem.redis.WaitingLine;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;

/** Records what happens to tickets (Redis daily stats + Micrometer) and builds reports. */
@Service
public class StatsService {

    private final StatsRepository stats;
    private final QueueMetrics metrics;
    private final WaitingLine waitingLine;
    private final CounterRepository counters;
    private final WaitTimeService waitTimes;
    private final Clock clock;

    public StatsService(
            StatsRepository stats,
            QueueMetrics metrics,
            WaitingLine waitingLine,
            CounterRepository counters,
            WaitTimeService waitTimes,
            Clock clock) {
        this.stats = stats;
        this.metrics = metrics;
        this.waitingLine = waitingLine;
        this.counters = counters;
        this.waitTimes = waitTimes;
        this.clock = clock;
    }

    public void ticketIssued(Location location, Ticket ticket) {
        stats.increment(location.id(), today(location), ticket.queue(), Metric.ISSUED, 1);
        metrics.issued(location.id(), ticket.queue());
    }

    /** Wait time is only counted on the first call, not on calls after a transfer. */
    public void ticketCalled(Location location, Ticket ticket) {
        if (ticket.callCount() == 1 && ticket.transferCount() == 0) {
            LocalDate day = today(location);
            stats.increment(location.id(), day, ticket.queue(), Metric.CALLED, 1);
            stats.increment(location.id(), day, ticket.queue(), Metric.WAIT_MS, ticket.waitTime().toMillis());
            metrics.waited(location.id(), ticket.queue(), ticket.waitTime());
        }
    }

    public void ticketClosed(Location location, Ticket ticket) {
        LocalDate day = today(location);
        Metric metric = switch (ticket.status()) {
            case FINISHED -> Metric.FINISHED;
            case NO_SHOW -> Metric.NO_SHOW;
            case CANCELLED -> Metric.CANCELLED;
            default -> throw new IllegalArgumentException("Not closed: " + ticket.status());
        };
        stats.increment(location.id(), day, ticket.queue(), metric, 1);
        metrics.closed(location.id(), ticket.queue(), ticket.status().name().toLowerCase());
        if (ticket.status() == TicketStatus.FINISHED) {
            ticket.serviceTime().ifPresent(duration -> {
                stats.increment(location.id(), day, ticket.queue(), Metric.SERVICE_MS, duration.toMillis());
                stats.addServiceTime(location.id(), ticket.queue(), duration);
                metrics.served(location.id(), ticket.queue(), duration);
            });
        }
    }

    public void ticketTransferred(Location location, String fromQueue) {
        stats.increment(location.id(), today(location), fromQueue, Metric.TRANSFERRED, 1);
        metrics.transferred(location.id(), fromQueue);
    }

    public record QueueReport(
            String queue,
            String name,
            long issued,
            long called,
            long finished,
            long noShow,
            long cancelled,
            long transferred,
            long waiting,
            Long averageWaitSeconds,
            Long averageServiceSeconds,
            Long estimatedWaitSeconds) {}

    public record CounterSummary(long open, long paused, long serving) {}

    public record LocationReport(String locationId, LocalDate date, List<QueueReport> queues, CounterSummary counters) {}

    public LocationReport report(Location location, LocalDate date) {
        Map<Object, Object> day = stats.day(location.id(), date);
        List<QueueReport> queues = location.queues().stream().map(q -> queueReport(location, q, day)).toList();
        List<Counter> all = counters.findAll(location.id());
        CounterSummary summary = new CounterSummary(
                all.stream().filter(c -> c.status() == CounterStatus.OPEN).count(),
                all.stream().filter(c -> c.status() == CounterStatus.PAUSED).count(),
                all.stream().filter(c -> c.currentTicketId() != null).count());
        return new LocationReport(location.id(), date, queues, summary);
    }

    private QueueReport queueReport(Location location, QueueDefinition q, Map<Object, Object> day) {
        long called = read(day, Metric.CALLED, q.code());
        long finished = read(day, Metric.FINISHED, q.code());
        return new QueueReport(
                q.code(),
                q.name(),
                read(day, Metric.ISSUED, q.code()),
                called,
                finished,
                read(day, Metric.NO_SHOW, q.code()),
                read(day, Metric.CANCELLED, q.code()),
                read(day, Metric.TRANSFERRED, q.code()),
                waitingLine.size(location.id(), q.code()),
                average(read(day, Metric.WAIT_MS, q.code()), called),
                average(read(day, Metric.SERVICE_MS, q.code()), finished),
                waitTimes.estimateForNewTicket(location.id(), q.code()).map(d -> d.toSeconds()).orElse(null));
    }

    private static long read(Map<Object, Object> day, Metric metric, String queue) {
        Object value = day.get(metric.field(queue));
        return value == null ? 0 : Long.parseLong((String) value);
    }

    private static Long average(long totalMillis, long count) {
        return count == 0 ? null : totalMillis / count / 1000;
    }

    private LocalDate today(Location location) {
        return LocalDate.ofInstant(clock.instant(), location.zone());
    }
}
