package com.queuesystem.service;

import static com.queuesystem.domain.SelectionStrategy.STRICT_PRIORITY;
import static com.queuesystem.domain.SelectionStrategy.WEIGHTED;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.queuesystem.RedisIntegrationTest;
import com.queuesystem.domain.Call;
import com.queuesystem.domain.ErrorCode;
import com.queuesystem.domain.QueueDefinition;
import com.queuesystem.domain.QueueException;
import com.queuesystem.domain.QueueWeight;
import com.queuesystem.domain.SelectionStrategy;
import com.queuesystem.domain.Ticket;
import com.queuesystem.domain.TicketStatus;
import com.queuesystem.redis.DisplayBoard;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class QueueFlowIntegrationTest extends RedisIntegrationTest {

    @Autowired
    TicketService tickets;

    @Autowired
    CounterService counters;

    @Autowired
    LocationService locations;

    @Autowired
    StatsService stats;

    @Autowired
    DisplayBoard display;

    private void counter(String id, SelectionStrategy strategy, QueueWeight... queues) {
        counters.save(LOC, id, "Guichê " + id, List.of(queues), strategy);
    }

    private void counter(String id, String... queues) {
        counters.save(LOC, id, "Guichê " + id,
                java.util.Arrays.stream(queues).map(q -> new QueueWeight(q, 1)).toList(), STRICT_PRIORITY);
    }

    private Ticket issue(String queue) {
        clock.advance(Duration.ofSeconds(1));
        return tickets.issue(LOC, queue);
    }

    private static void assertError(ErrorCode code, ThrowingCallable call) {
        assertThatThrownBy(call).isInstanceOf(QueueException.class)
                .extracting(e -> ((QueueException) e).code()).isEqualTo(code);
    }

    // ------------------------------------------------------------------ phase 1

    @Test
    void issuesSequentialCodesPerQueue() {
        assertThat(issue("N").code()).isEqualTo("N001");
        assertThat(issue("N").code()).isEqualTo("N002");
        assertThat(issue("p").code()).isEqualTo("P001");
        assertThat(tickets.view(issue("N")).ticketsAhead()).isEqualTo(2);
    }

    @Test
    void numberingRestartsOnANewLocalDay() {
        // 02:59 UTC on the 25th is still the 24th in São Paulo (UTC-3).
        clock.set(Instant.parse("2026-11-25T02:59:00Z"));
        assertThat(tickets.issue(LOC, "N").id()).isEqualTo("20261124-N001");
        clock.set(Instant.parse("2026-11-25T03:00:00Z"));
        assertThat(tickets.issue(LOC, "N").id()).isEqualTo("20261125-N001");
    }

    @Test
    void unknownQueueOrLocationIsRejected() {
        assertError(ErrorCode.QUEUE_NOT_FOUND, () -> tickets.issue(LOC, "X"));
        assertError(ErrorCode.LOCATION_NOT_FOUND, () -> tickets.issue("nowhere", "N"));
    }

    @Test
    void fullServiceFlow() {
        counter("c1", "N");
        Ticket issued = issue("N");

        Ticket called = counters.callNext(LOC, "c1").orElseThrow();
        assertThat(called.id()).isEqualTo(issued.id());
        assertThat(tickets.view(called).counterName()).isEqualTo("Guichê c1");

        clock.advance(Duration.ofSeconds(20));
        assertThat(counters.recall(LOC, "c1").callCount()).isEqualTo(2);
        assertThat(counters.start(LOC, "c1").status()).isEqualTo(TicketStatus.IN_SERVICE);
        clock.advance(Duration.ofMinutes(5));
        assertThat(counters.finish(LOC, "c1").status()).isEqualTo(TicketStatus.FINISHED);
        assertThat(counters.get(LOC, "c1").currentTicketId()).isNull();

        assertThat(display.latest(LOC)).extracting(Call::recall).containsExactly(true, false);
    }

    @Test
    void cannotCallNextWhileServing() {
        counter("c1", "N");
        issue("N");
        issue("N");
        counters.callNext(LOC, "c1");
        assertError(ErrorCode.COUNTER_SERVING, () -> counters.callNext(LOC, "c1"));
    }

    @Test
    void cancelledTicketIsNeverCalled() {
        counter("c1", "N");
        Ticket ticket = issue("N");
        assertThat(tickets.cancelByToken(ticket.publicToken()).status()).isEqualTo(TicketStatus.CANCELLED);
        assertThat(counters.callNext(LOC, "c1")).isEmpty();
        assertError(ErrorCode.TICKET_NOT_WAITING, () -> tickets.cancel(LOC, ticket.id()));
    }

    @Test
    void concurrentCountersNeverGetTheSameTicket() throws Exception {
        int n = 8;
        for (int i = 0; i < n; i++) {
            counter("c" + i, "N");
            issue("N");
        }
        Set<String> called = ConcurrentHashMap.newKeySet();
        List<Throwable> errors = Collections.synchronizedList(new ArrayList<>());
        CountDownLatch start = new CountDownLatch(1);
        try (ExecutorService pool = Executors.newFixedThreadPool(n)) {
            for (int i = 0; i < n; i++) {
                String id = "c" + i;
                pool.submit(() -> {
                    try {
                        start.await();
                        counters.callNext(LOC, id).ifPresent(t -> called.add(t.id()));
                    } catch (Throwable e) {
                        errors.add(e);
                    }
                });
            }
            start.countDown();
        }
        assertThat(errors).isEmpty();
        assertThat(called).hasSize(n);
    }

    // ------------------------------------------------------------------ phase 2: selection

    private List<String> callAll(String counterId, int times) {
        List<String> queues = new ArrayList<>();
        for (int i = 0; i < times; i++) {
            Optional<Ticket> t = counters.callNext(LOC, counterId);
            if (t.isEmpty()) {
                break;
            }
            queues.add(t.get().queue());
            counters.finish(LOC, counterId);
        }
        return queues;
    }

    @Test
    void strictPriorityServesFirstQueueThenOldestFirst() {
        counter("c1", "P", "N");
        Ticket n1 = issue("N");
        Ticket n2 = issue("N");
        Ticket p1 = issue("P");
        List<String> codes = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            codes.add(counters.callNext(LOC, "c1").orElseThrow().code());
            counters.finish(LOC, "c1");
        }
        assertThat(codes).containsExactly(p1.code(), n1.code(), n2.code());
    }

    @Test
    void weightedServesTwoPriorityForEachGeneral() {
        counter("c1", WEIGHTED, new QueueWeight("P", 2), new QueueWeight("N", 1));
        for (int i = 0; i < 6; i++) {
            issue("P");
            issue("N");
        }
        List<String> first9 = callAll("c1", 9);
        assertThat(first9).containsExactly("P", "N", "P", "P", "N", "P", "P", "N", "P");
        // P is exhausted (6 served); the rest are N, with no gaps.
        assertThat(callAll("c1", 10)).containsExactly("N", "N", "N");
    }

    @Test
    void weightedDoesNotStarveLowerQueue() {
        counter("c1", WEIGHTED, new QueueWeight("P", 3), new QueueWeight("N", 1));
        for (int i = 0; i < 20; i++) {
            issue("P");
        }
        issue("N");
        assertThat(callAll("c1", 4)).contains("N");
    }

    @Test
    void counterOnlyTakesItsOwnQueues() {
        counter("c1", "R");
        issue("N");
        assertThat(counters.callNext(LOC, "c1")).isEmpty();
    }

    // ------------------------------------------------------------------ phase 2: transfer

    @Test
    void transferToQueueKeepsPlaceByIssueTime() {
        counter("c1", "N");
        counter("c2", "R");
        Ticket n1 = issue("N");
        Ticket r1 = issue("R"); // issued after n1
        counters.callNext(LOC, "c1");

        Ticket moved = counters.transfer(LOC, "c1", "R", null);
        assertThat(moved.queue()).isEqualTo("R");
        assertThat(moved.status()).isEqualTo(TicketStatus.WAITING);
        assertThat(counters.get(LOC, "c1").currentTicketId()).isNull();
        assertThat(tickets.view(tickets.get(LOC, n1.id())).ticketsAhead()).isZero();

        assertThat(counters.callNext(LOC, "c2").orElseThrow().code()).isEqualTo(n1.code());
        counters.finish(LOC, "c2");
        assertThat(counters.callNext(LOC, "c2").orElseThrow().code()).isEqualTo(r1.code());
    }

    @Test
    void transferToCounterGoesBeforeItsQueues() {
        counter("c1", "N");
        counter("c2", "P");
        Ticket n1 = issue("N");
        issue("P");
        counters.callNext(LOC, "c1");
        counters.transfer(LOC, "c1", null, "c2");
        assertThat(counters.transfersWaiting(counters.get(LOC, "c2"))).isEqualTo(1);

        Ticket next = counters.callNext(LOC, "c2").orElseThrow();
        assertThat(next.code()).isEqualTo(n1.code());
        assertThat(next.targetCounterId()).isNull();
        assertThat(next.callCount()).isEqualTo(2);
    }

    @Test
    void invalidTransfers() {
        counter("c1", "N");
        issue("N");
        assertError(ErrorCode.COUNTER_IDLE, () -> counters.transfer(LOC, "c1", "R", null));
        counters.callNext(LOC, "c1");
        assertError(ErrorCode.INVALID_TRANSFER, () -> counters.transfer(LOC, "c1", null, null));
        assertError(ErrorCode.INVALID_TRANSFER, () -> counters.transfer(LOC, "c1", "R", "c2"));
        assertError(ErrorCode.INVALID_TRANSFER, () -> counters.transfer(LOC, "c1", null, "c1"));
        assertError(ErrorCode.COUNTER_NOT_FOUND, () -> counters.transfer(LOC, "c1", null, "ghost"));
        assertError(ErrorCode.QUEUE_NOT_FOUND, () -> counters.transfer(LOC, "c1", "X", null));
    }

    @Test
    void cannotDeleteCounterWithTransfersWaiting() {
        counter("c1", "N");
        counter("c2", "P");
        issue("N");
        counters.callNext(LOC, "c1");
        counters.transfer(LOC, "c1", null, "c2");
        assertError(ErrorCode.COUNTER_HAS_TRANSFERS, () -> counters.delete(LOC, "c2"));
    }

    // ------------------------------------------------------------------ phase 2: pause

    @Test
    void pausedCounterCannotCall() {
        counter("c1", "N");
        issue("N");
        counters.pause(LOC, "c1");
        assertError(ErrorCode.COUNTER_PAUSED, () -> counters.callNext(LOC, "c1"));
        counters.resume(LOC, "c1");
        assertThat(counters.callNext(LOC, "c1")).isPresent();
    }

    @Test
    void cannotPauseWhileServing() {
        counter("c1", "N");
        issue("N");
        counters.callNext(LOC, "c1");
        assertError(ErrorCode.COUNTER_SERVING, () -> counters.pause(LOC, "c1"));
    }

    @Test
    void savingCounterKeepsStatusAndCurrentTicket() {
        counter("c1", "N");
        counters.pause(LOC, "c1");
        counter("c1", "N", "P");
        assertThat(counters.get(LOC, "c1").status()).isEqualTo(com.queuesystem.domain.CounterStatus.PAUSED);
    }

    // ------------------------------------------------------------------ phase 2: estimates

    @Test
    void estimateUsesDefaultServiceTimeAndOpenCounters() {
        issue("N");
        Ticket second = issue("N");
        // No counter open for N: no estimate.
        assertThat(tickets.view(second).estimatedWaitSeconds()).isNull();

        counter("c1", "N");
        counter("c2", "N");
        // 1 ahead × 5 min default ÷ 2 counters = 150 s
        assertThat(tickets.view(second).estimatedWaitSeconds()).isEqualTo(150);

        counters.pause(LOC, "c2");
        assertThat(tickets.view(second).estimatedWaitSeconds()).isEqualTo(300);
    }

    @Test
    void estimateLearnsFromRealServiceTimes() {
        counter("c1", "N");
        for (int i = 0; i < 2; i++) {
            issue("N");
            counters.callNext(LOC, "c1");
            clock.advance(Duration.ofMinutes(2));
            counters.finish(LOC, "c1");
        }
        issue("N");
        Ticket last = issue("N");
        // 1 ahead × 2 min average ÷ 1 counter
        assertThat(tickets.view(last).estimatedWaitSeconds()).isEqualTo(120);
    }

    // ------------------------------------------------------------------ phase 4: stats and locations

    @Test
    void dailyReportCountsOutcomesAndAverages() {
        counter("c1", "N");
        issue("N");
        issue("N");
        Ticket cancelled = issue("N");
        tickets.cancel(LOC, cancelled.id());

        clock.advance(Duration.ofMinutes(4));
        counters.callNext(LOC, "c1");
        clock.advance(Duration.ofMinutes(3));
        counters.finish(LOC, "c1");
        counters.callNext(LOC, "c1");
        counters.noShow(LOC, "c1");

        var report = stats.report(locations.get(LOC), java.time.LocalDate.of(2026, 11, 24));
        var n = report.queues().stream().filter(q -> q.queue().equals("N")).findFirst().orElseThrow();
        assertThat(n.issued()).isEqualTo(3);
        assertThat(n.called()).isEqualTo(2);
        assertThat(n.finished()).isEqualTo(1);
        assertThat(n.noShow()).isEqualTo(1);
        assertThat(n.cancelled()).isEqualTo(1);
        assertThat(n.averageServiceSeconds()).isEqualTo(180);
        // first waited 4m02s (issued at +1s... see issue()), second 7m01s → average ≈ 5m31s
        assertThat(n.averageWaitSeconds()).isBetween(300L, 360L);
        assertThat(report.counters().open()).isEqualTo(1);
    }

    @Test
    void locationsAreIsolated() {
        locations.save("norte", "Unidade Norte", ZoneId.of("America/Manaus"),
                List.of(new QueueDefinition("N", "Geral")));
        counters.save("norte", "c1", "Guichê 1", List.of(new QueueWeight("N", 1)), STRICT_PRIORITY);
        counter("c1", "N");

        Ticket centro = issue("N");
        Ticket norte = tickets.issue("norte", "N");
        assertThat(norte.code()).isEqualTo("N001");

        assertThat(counters.callNext("norte", "c1").orElseThrow().id()).isEqualTo(norte.id());
        assertThat(counters.callNext(LOC, "c1").orElseThrow().id()).isEqualTo(centro.id());
        assertThat(display.latest("norte")).hasSize(1);
    }

    @Test
    void cannotRemoveQueueInUse() {
        counter("c1", "R");
        var current = locations.get(LOC);
        List<QueueDefinition> withoutR = current.queues().stream().filter(q -> !q.code().equals("R")).toList();
        assertError(ErrorCode.QUEUE_IN_USE, () -> locations.save(LOC, current.name(), current.zone(), withoutR));
        counters.delete(LOC, "c1");
        locations.save(LOC, current.name(), current.zone(), withoutR);
        assertThat(locations.get(LOC).queueCodes()).containsExactly("P", "N");
    }

    @Test
    void cannotDeleteLocationInUse() {
        counter("c1", "N");
        assertError(ErrorCode.LOCATION_IN_USE, () -> locations.delete(LOC));
    }

    @Nested
    class Users {

        @Autowired
        UserService users;

        @Test
        void cannotRemoveLastAdmin() {
            assertError(ErrorCode.LAST_ADMIN, () -> users.delete("admin"));
            assertError(ErrorCode.LAST_ADMIN, () -> users.save("admin", "Admin", null,
                    com.queuesystem.domain.Role.ATTENDANT, Set.of(LOC)));
        }

        @Test
        void newUserNeedsPassword() {
            assertError(ErrorCode.INVALID_REQUEST, () -> users.save("ana", "Ana", null,
                    com.queuesystem.domain.Role.ATTENDANT, Set.of(LOC)));
        }
    }
}
