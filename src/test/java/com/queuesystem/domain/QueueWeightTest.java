package com.queuesystem.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class QueueWeightTest {

    @Test
    void roundTrips() {
        assertThat(QueueWeight.parse(new QueueWeight("P", 3).serialize())).isEqualTo(new QueueWeight("P", 3));
    }

    @Test
    void defaultsToWeightOne() {
        assertThat(QueueWeight.parse("N")).isEqualTo(new QueueWeight("N", 1));
    }
}
