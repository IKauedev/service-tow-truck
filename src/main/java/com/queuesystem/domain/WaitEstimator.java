package com.queuesystem.domain;

import java.time.Duration;
import java.util.List;
import java.util.Optional;

/**
 * Estimates waiting time from recent service times.
 *
 * <p>Model: {@code ticketsAhead × averageServiceTime ÷ openCounters}. It is an
 * approximation: it ignores the ticket already being served and, for counters that
 * serve several queues, the share of time they give to each queue.
 */
public final class WaitEstimator {

    private WaitEstimator() {}

    /** Average of the samples, or {@code fallback} when there are none. */
    public static Duration averageServiceTime(List<Duration> samples, Duration fallback) {
        if (samples.isEmpty()) {
            return fallback;
        }
        long totalMillis = samples.stream().mapToLong(Duration::toMillis).sum();
        return Duration.ofMillis(totalMillis / samples.size());
    }

    /** Empty when no counter is open for the queue (no meaningful estimate). */
    public static Optional<Duration> estimate(long ticketsAhead, Duration averageServiceTime, int openCounters) {
        if (openCounters <= 0) {
            return Optional.empty();
        }
        if (ticketsAhead <= 0) {
            return Optional.of(Duration.ZERO);
        }
        long seconds = Math.round((double) ticketsAhead * averageServiceTime.toSeconds() / openCounters);
        return Optional.of(Duration.ofSeconds(seconds));
    }
}
