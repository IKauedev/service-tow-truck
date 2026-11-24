package com.queuesystem.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

class TicketStatusTest {

    @Test
    void waitingTicketCanBeCalledOrCancelled() {
        assertThat(TicketStatus.WAITING.nextAllowed())
                .containsExactlyInAnyOrder(TicketStatus.CALLED, TicketStatus.CANCELLED);
    }

    @Test
    void calledTicketCanStartFinishOrBeMarkedNoShow() {
        assertThat(TicketStatus.CALLED.nextAllowed())
                .containsExactlyInAnyOrder(TicketStatus.IN_SERVICE, TicketStatus.FINISHED, TicketStatus.NO_SHOW);
    }

    @Test
    void inServiceTicketCanOnlyFinish() {
        assertThat(TicketStatus.IN_SERVICE.nextAllowed()).containsExactly(TicketStatus.FINISHED);
    }

    @ParameterizedTest
    @EnumSource(value = TicketStatus.class, names = {"FINISHED", "NO_SHOW", "CANCELLED"})
    void finalStatusesGoNowhere(TicketStatus status) {
        assertThat(status.nextAllowed()).isEmpty();
        assertThat(status.isActiveAtCounter()).isFalse();
    }

    @Test
    void onlyCalledAndInServiceOccupyACounter() {
        assertThat(TicketStatus.CALLED.isActiveAtCounter()).isTrue();
        assertThat(TicketStatus.IN_SERVICE.isActiveAtCounter()).isTrue();
        assertThat(TicketStatus.WAITING.isActiveAtCounter()).isFalse();
    }
}
