package com.queuesystem.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import org.junit.jupiter.api.Test;

class TicketTest {

    private static final Instant T0 = Instant.parse("2026-11-24T12:00:00Z");

    private static Ticket waiting() {
        return new Ticket("20261124-N001", "N001", "N", TicketStatus.WAITING, T0, null, null, null, 0);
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
        assertThat(called.calledAt()).isEqualTo(T0.plusSeconds(60));
        assertThat(called.callCount()).isEqualTo(1);
    }

    @Test
    void recallIncrementsCountAndKeepsStatus() {
        Ticket recalled = waiting().calledBy("c1", T0).recalled(T0.plusSeconds(30));
        assertThat(recalled.status()).isEqualTo(TicketStatus.CALLED);
        assertThat(recalled.callCount()).isEqualTo(2);
        assertThat(recalled.calledAt()).isEqualTo(T0.plusSeconds(30));
    }

    @Test
    void cannotRecallTicketInService() {
        Ticket inService = waiting().calledBy("c1", T0).withStatus(TicketStatus.IN_SERVICE);
        assertThatThrownBy(() -> inService.recalled(T0)).isInstanceOf(InvalidTransitionException.class);
    }

    @Test
    void cannotFinishWaitingTicket() {
        assertThatThrownBy(() -> waiting().closed(TicketStatus.FINISHED, T0))
                .isInstanceOf(InvalidTransitionException.class)
                .hasMessageContaining("WAITING");
    }

    @Test
    void closingSetsFinishedAt() {
        Ticket done = waiting().calledBy("c1", T0).closed(TicketStatus.FINISHED, T0.plusSeconds(300));
        assertThat(done.status()).isEqualTo(TicketStatus.FINISHED);
        assertThat(done.finishedAt()).isEqualTo(T0.plusSeconds(300));
        assertThat(done.counterId()).isEqualTo("c1");
    }
}
