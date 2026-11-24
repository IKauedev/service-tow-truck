package com.queuesystem.service;

import com.queuesystem.config.AppProperties;
import com.queuesystem.domain.CounterStatus;
import com.queuesystem.domain.Ticket;
import com.queuesystem.domain.TicketStatus;
import com.queuesystem.domain.WaitEstimator;
import com.queuesystem.redis.CounterRepository;
import com.queuesystem.redis.StatsRepository;
import com.queuesystem.redis.WaitingLine;
import java.time.Duration;
import java.util.Optional;
import org.springframework.stereotype.Service;

/** Estimated waiting time, from the recent service times of each queue. */
@Service
public class WaitTimeService {

    private final StatsRepository stats;
    private final CounterRepository counters;
    private final WaitingLine waitingLine;
    private final AppProperties props;

    public WaitTimeService(StatsRepository stats, CounterRepository counters, WaitingLine waitingLine, AppProperties props) {
        this.stats = stats;
        this.counters = counters;
        this.waitingLine = waitingLine;
        this.props = props;
    }

    public Duration averageServiceTime(String locationId, String queue) {
        return WaitEstimator.averageServiceTime(stats.recentServiceTimes(locationId, queue), props.defaultServiceTime());
    }

    public int openCountersFor(String locationId, String queue) {
        return (int) counters.findAll(locationId).stream()
                .filter(c -> c.status() == CounterStatus.OPEN && c.serves(queue))
                .count();
    }

    /** Estimate for a waiting ticket; empty if it is not waiting or no counter is open. */
    public Optional<Duration> estimate(Ticket ticket, long ticketsAhead) {
        if (ticket.status() != TicketStatus.WAITING) {
            return Optional.empty();
        }
        Duration average = averageServiceTime(ticket.locationId(), ticket.queue());
        if (ticket.targetCounterId() != null) {
            boolean open = counters.findById(ticket.locationId(), ticket.targetCounterId())
                    .map(c -> c.status() == CounterStatus.OPEN).orElse(false);
            return WaitEstimator.estimate(ticketsAhead, average, open ? 1 : 0);
        }
        return WaitEstimator.estimate(ticketsAhead, average, openCountersFor(ticket.locationId(), ticket.queue()));
    }

    /** Estimate for someone taking a ticket now. */
    public Optional<Duration> estimateForNewTicket(String locationId, String queue) {
        return WaitEstimator.estimate(
                waitingLine.size(locationId, queue),
                averageServiceTime(locationId, queue),
                openCountersFor(locationId, queue));
    }
}
