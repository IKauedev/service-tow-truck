package com.queuesystem.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;

class WaitEstimatorTest {

    @Test
    void averagesSamples() {
        assertThat(WaitEstimator.averageServiceTime(
                List.of(Duration.ofMinutes(2), Duration.ofMinutes(4)), Duration.ofMinutes(10)))
                .isEqualTo(Duration.ofMinutes(3));
    }

    @Test
    void usesFallbackWithoutSamples() {
        assertThat(WaitEstimator.averageServiceTime(List.of(), Duration.ofMinutes(5))).isEqualTo(Duration.ofMinutes(5));
    }

    @Test
    void dividesWorkAmongOpenCounters() {
        assertThat(WaitEstimator.estimate(6, Duration.ofMinutes(4), 2)).contains(Duration.ofMinutes(12));
    }

    @Test
    void nobodyAheadMeansNoWait() {
        assertThat(WaitEstimator.estimate(0, Duration.ofMinutes(4), 1)).contains(Duration.ZERO);
    }

    @Test
    void noEstimateWithoutOpenCounters() {
        assertThat(WaitEstimator.estimate(3, Duration.ofMinutes(4), 0)).isEmpty();
    }
}
