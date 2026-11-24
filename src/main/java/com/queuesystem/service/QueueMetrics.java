package com.queuesystem.service;

import com.queuesystem.redis.WaitingLine;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.time.Duration;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

/**
 * Micrometer metrics (exported at {@code /actuator/prometheus}). These are per app
 * instance; sum them across instances in Prometheus. The admin report uses
 * {@link StatsService}, which is shared through Redis.
 */
@Component
public class QueueMetrics {

    private final MeterRegistry registry;
    private final WaitingLine waitingLine;
    private final Set<String> watchedLines = ConcurrentHashMap.newKeySet();

    public QueueMetrics(MeterRegistry registry, WaitingLine waitingLine) {
        this.registry = registry;
        this.waitingLine = waitingLine;
    }

    public void issued(String location, String queue) {
        watch(location, queue);
        registry.counter("queue.tickets.issued", "location", location, "queue", queue).increment();
    }

    public void closed(String location, String queue, String outcome) {
        registry.counter("queue.tickets.closed", "location", location, "queue", queue, "outcome", outcome).increment();
    }

    public void transferred(String location, String fromQueue) {
        registry.counter("queue.tickets.transferred", "location", location, "queue", fromQueue).increment();
    }

    public void waited(String location, String queue, Duration duration) {
        timer("queue.wait.time", location, queue).record(duration);
    }

    public void served(String location, String queue, Duration duration) {
        timer("queue.service.time", location, queue).record(duration);
    }

    /** Registers a gauge with the current size of a waiting line (once per line). */
    public void watch(String location, String queue) {
        if (watchedLines.add(location + "/" + queue)) {
            Gauge.builder("queue.waiting", waitingLine, line -> line.size(location, queue))
                    .description("Tickets waiting in a queue")
                    .tag("location", location)
                    .tag("queue", queue)
                    .strongReference(true)
                    .register(registry);
        }
    }

    private Timer timer(String name, String location, String queue) {
        return Timer.builder(name)
                .tag("location", location)
                .tag("queue", queue)
                .publishPercentileHistogram()
                .register(registry);
    }
}
