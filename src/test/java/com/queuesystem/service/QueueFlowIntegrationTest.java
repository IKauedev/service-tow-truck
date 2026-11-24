package com.queuesystem.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.queuesystem.RedisIntegrationTest;
import com.queuesystem.domain.Call;
import com.queuesystem.domain.InvalidTransitionException;
import com.queuesystem.domain.NotFoundException;
import com.queuesystem.domain.Ticket;
import com.queuesystem.domain.TicketStatus;
import com.queuesystem.redis.DisplayBoard;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class QueueFlowIntegrationTest extends RedisIntegrationTest {

    @Autowired
    TicketService tickets;

    @Autowired
    CounterService counters;

    @Autowired
    DisplayBoard display;

    @Test
    void issuesSequentialCodesPerQueue() {
        assertThat(tickets.issue("N").code()).isEqualTo("N001");
        assertThat(tickets.issue("N").code()).isEqualTo("N002");
        assertThat(tickets.issue("p").code()).isEqualTo("P001");
        assertThat(tickets.queueSizes()).containsEntry("N", 2L).containsEntry("P", 1L).containsEntry("R", 0L);
    }

    @Test
    void numberingRestartsOnANewLocalDay() {
        // 02:59 UTC on the 25th is still the 24th in São Paulo (UTC-3).
        clock.set(java.time.Instant.parse("2026-11-25T02:59:00Z"));
        assertThat(tickets.issue("N").id()).isEqualTo("20261124-N001");
        clock.set(java.time.Instant.parse("2026-11-25T03:00:00Z"));
        Ticket nextDay = tickets.issue("N");
        assertThat(nextDay.code()).isEqualTo("N001");
        assertThat(nextDay.id()).isEqualTo("20261125-N001");
    }

    @Test
    void unknownQueueIsRejected() {
        assertThatThrownBy(() -> tickets.issue("X")).isInstanceOf(NotFoundException.class);
    }

    @Test
    void reportsTicketsAhead() {
        tickets.issue("N");
        clock.advance(Duration.ofSeconds(1));
        Ticket second = tickets.issue("N");
        assertThat(tickets.ticketsAhead(second)).contains(1L);
    }

    @Test
    void fullServiceFlow() {
        counters.save("c1", "Counter 1", List.of("N"));
        Ticket issued = tickets.issue("N");

        Ticket called = counters.callNext("c1").orElseThrow();
        assertThat(called.id()).isEqualTo(issued.id());
        assertThat(called.status()).isEqualTo(TicketStatus.CALLED);
        assertThat(counters.get("c1").currentTicketId()).isEqualTo(issued.id());
        assertThat(tickets.ticketsAhead(tickets.get(issued.id()))).isEmpty();

        clock.advance(Duration.ofSeconds(20));
        assertThat(counters.recall("c1").callCount()).isEqualTo(2);
        assertThat(counters.start("c1").status()).isEqualTo(TicketStatus.IN_SERVICE);

        clock.advance(Duration.ofMinutes(5));
        Ticket finished = counters.finish("c1");
        assertThat(finished.status()).isEqualTo(TicketStatus.FINISHED);
        assertThat(finished.finishedAt()).isEqualTo(clock.instant());
        assertThat(counters.get("c1").currentTicketId()).isNull();

        List<Call> calls = display.latest();
        assertThat(calls).extracting(Call::recall).containsExactly(true, false);
        assertThat(calls).extracting(Call::counterName).containsOnly("Counter 1");
    }

    @Test
    void callsInPriorityOrderThenOldestFirst() {
        counters.save("c1", "Counter 1", List.of("P", "N"));
        Ticket n1 = tickets.issue("N");
        clock.advance(Duration.ofSeconds(1));
        Ticket n2 = tickets.issue("N");
        clock.advance(Duration.ofSeconds(1));
        Ticket p1 = tickets.issue("P");

        List<String> order = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            order.add(counters.callNext("c1").orElseThrow().code());
            counters.finish("c1");
        }
        assertThat(order).containsExactly(p1.code(), n1.code(), n2.code());
        assertThat(counters.callNext("c1")).isEmpty();
    }

    @Test
    void counterOnlyTakesItsOwnQueues() {
        counters.save("c1", "Counter 1", List.of("R"));
        tickets.issue("N");
        assertThat(counters.callNext("c1")).isEmpty();
    }

    @Test
    void cannotCallNextWhileServing() {
        counters.save("c1", "Counter 1", List.of("N"));
        tickets.issue("N");
        tickets.issue("N");
        counters.callNext("c1");
        assertThatThrownBy(() -> counters.callNext("c1"))
                .isInstanceOf(InvalidTransitionException.class)
                .hasMessageContaining("N001");
    }

    @Test
    void noShowFreesTheCounter() {
        counters.save("c1", "Counter 1", List.of("N"));
        tickets.issue("N");
        counters.callNext("c1");
        assertThat(counters.noShow("c1").status()).isEqualTo(TicketStatus.NO_SHOW);
        assertThat(counters.get("c1").currentTicketId()).isNull();
    }

    @Test
    void cancelledTicketIsNeverCalled() {
        counters.save("c1", "Counter 1", List.of("N"));
        Ticket ticket = tickets.issue("N");
        assertThat(tickets.cancel(ticket.id()).status()).isEqualTo(TicketStatus.CANCELLED);
        assertThat(counters.callNext("c1")).isEmpty();
        assertThatThrownBy(() -> tickets.cancel(ticket.id())).isInstanceOf(InvalidTransitionException.class);
    }

    @Test
    void savingCounterKeepsCurrentTicket() {
        counters.save("c1", "Counter 1", List.of("N"));
        Ticket ticket = tickets.issue("N");
        counters.callNext("c1");
        counters.save("c1", "Desk A", List.of("N", "P"));
        assertThat(counters.get("c1").currentTicketId()).isEqualTo(ticket.id());
        assertThat(counters.get("c1").name()).isEqualTo("Desk A");
    }

    @Test
    void cannotDeleteCounterWhileServing() {
        counters.save("c1", "Counter 1", List.of("N"));
        tickets.issue("N");
        counters.callNext("c1");
        assertThatThrownBy(() -> counters.delete("c1")).isInstanceOf(InvalidTransitionException.class);
        counters.finish("c1");
        counters.delete("c1");
        assertThat(counters.list()).isEmpty();
    }

    @Test
    void concurrentCountersNeverGetTheSameTicket() throws Exception {
        int counterCount = 8;
        for (int i = 0; i < counterCount; i++) {
            counters.save("c" + i, "Counter " + i, List.of("N"));
        }
        for (int i = 0; i < counterCount; i++) {
            tickets.issue("N");
        }

        Set<String> called = ConcurrentHashMap.newKeySet();
        List<Throwable> errors = Collections.synchronizedList(new ArrayList<>());
        CountDownLatch start = new CountDownLatch(1);
        try (ExecutorService pool = Executors.newFixedThreadPool(counterCount)) {
            for (int i = 0; i < counterCount; i++) {
                String id = "c" + i;
                pool.submit(() -> {
                    try {
                        start.await();
                        Optional<Ticket> t = counters.callNext(id);
                        t.ifPresent(ticket -> called.add(ticket.id()));
                    } catch (Throwable e) {
                        errors.add(e);
                    }
                });
            }
            start.countDown();
        }
        assertThat(errors).isEmpty();
        assertThat(called).hasSize(counterCount);
        assertThat(tickets.queueSizes()).containsEntry("N", 0L);
    }
}
