package com.queuesystem.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class TicketTest {

    private static final Instant T0 = Instant.parse("2026-11-24T12:00:00Z");

    private static Ticket waiting() {
        return Ticket.issued("20261124-N001", "N001", "centro", "N", T0, "token");
    }

    @Test
    void formatsCodeWithAtLeastThreeDigits() {
        assertThat(Ticket.formatCode("P", 7)).isEqualTo("P007");
        assertThat(Ticket.formatCode("N", 123)).isEqualTo("N123");
        assertThat(Ticket.formatCode("N", 1234)).isEqualTo("N1234");
    }

    @Test
    void rejectsNonPositiveSequence() {
        assertThatThrownBy(() -> Ticket.formatCode("N", 0)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void callingSetsCounterTimeAndCount() {
        Ticket called = waiting().calledBy("c1", T0.plusSeconds(60));
        assertThat(called.status()).isEqualTo(TicketStatus.CALLED);
        assertThat(called.counterId()).isEqualTo("c1");
        assertThat(called.callCount()).isEqualTo(1);
        assertThat(called.waitTime()).isEqualTo(Duration.ofSeconds(60));
    }

    @Test
    void recallIncrementsCountAndKeepsStatus() {
        Ticket recalled = waiting().calledBy("c1", T0).recalled(T0.plusSeconds(30));
        assertThat(recalled.status()).isEqualTo(TicketStatus.CALLED);
        assertThat(recalled.callCount()).isEqualTo(2);
    }

    @Test
    void cannotRecallTicketInService() {
        Ticket inService = waiting().calledBy("c1", T0).started(T0);
        assertThatThrownBy(() -> inService.recalled(T0))
                .isInstanceOf(QueueException.class)
                .extracting(e -> ((QueueException) e).code()).isEqualTo(ErrorCode.INVALID_TRANSITION);
    }

    @Test
    void cannotFinishWaitingTicket() {
        assertThatThrownBy(() -> waiting().closed(TicketStatus.FINISHED, T0))
                .isInstanceOf(QueueException.class)
                .hasMessageContaining("WAITING");
    }

    @Test
    void serviceTimeCountsFromStartWhenStarted() {
        Ticket done = waiting().calledBy("c1", T0).started(T0.plusSeconds(60)).closed(TicketStatus.FINISHED, T0.plusSeconds(360));
        assertThat(done.serviceTime()).contains(Duration.ofMinutes(5));
    }

    @Test
    void serviceTimeCountsFromCallWhenNeverStarted() {
        Ticket done = waiting().calledBy("c1", T0).closed(TicketStatus.FINISHED, T0.plusSeconds(120));
        assertThat(done.serviceTime()).contains(Duration.ofMinutes(2));
    }

    @Test
    void transferToQueueKeepsCodeAndIssueTime() {
        Ticket moved = waiting().calledBy("c1", T0).started(T0).transferredToQueue("R");
        assertThat(moved.status()).isEqualTo(TicketStatus.WAITING);
        assertThat(moved.queue()).isEqualTo("R");
        assertThat(moved.code()).isEqualTo("N001");
        assertThat(moved.issuedAt()).isEqualTo(T0);
        assertThat(moved.counterId()).isNull();
        assertThat(moved.transferCount()).isEqualTo(1);
    }

    @Test
    void transferToCounterSetsTarget() {
        Ticket moved = waiting().calledBy("c1", T0).transferredToCounter("c2");
        assertThat(moved.targetCounterId()).isEqualTo("c2");
        assertThat(moved.queue()).isEqualTo("N");
        assertThat(moved.calledBy("c2", T0).targetCounterId()).isNull();
    }

    @Test
    void cannotTransferWaitingTicket() {
        assertThatThrownBy(() -> waiting().transferredToQueue("R")).isInstanceOf(QueueException.class);
    }
}
