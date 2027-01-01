package gg.modl.backend.infrastructure.overload;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

class MemoryBudgetTest {
    private static final long MEBIBYTE = 1024L * 1024;
    private static final long CAPACITY = 100 * MEBIBYTE;

    private static final long SMALL_SERVER_HEAP = 512 * MEBIBYTE;

    private final MemoryBudget budget = new MemoryBudget(CAPACITY, Duration.ofMillis(50));

    @Test
    void theCapacityFollowsTheHeap() {
        assertThat(MemoryBudget.capacityFor(1024 * MEBIBYTE)).isEqualTo(64 * MEBIBYTE);
        assertThat(MemoryBudget.capacityFor(128 * MEBIBYTE)).isEqualTo(MemoryBudget.SMALLEST);
        assertThat(MemoryBudget.capacityFor(64 * 1024 * MEBIBYTE)).isEqualTo(MemoryBudget.LARGEST);
    }

    @Test
    void strangersGetAtMostAQuarter() {
        MemoryLease first = budget.lease(RequestLane.PUBLIC);

        assertThat(first.reserve(CAPACITY / 4)).isTrue();
        assertThat(budget.lease(RequestLane.PUBLIC).reserve(MEBIBYTE)).isFalse();
        assertThat(budget.lease(RequestLane.PANEL).reserve(CAPACITY / 4)).isTrue();
    }

    @Test
    void aLoginCheckIsNeverRefused() {
        assertThat(budget.lease(RequestLane.PLUGIN).reserve(CAPACITY)).isTrue();

        assertThat(budget.lease(RequestLane.LOGIN).reserve(MEBIBYTE)).isTrue();
    }

    @Test
    void aSmallRequestIsNeverRefused() {
        assertThat(budget.lease(RequestLane.PUBLIC).reserve(CAPACITY / 4)).isTrue();

        assertThat(budget.lease(RequestLane.PUBLIC).reserve(MemoryLease.ALWAYS_GRANTED)).isTrue();
    }

    @Test
    void oneRequestLargerThanItsShareRunsAlone() {
        MemoryLease large = budget.lease(RequestLane.PANEL);

        assertThat(large.reserve(CAPACITY)).isTrue();
        assertThat(budget.lease(RequestLane.PANEL).reserve(MEBIBYTE)).isFalse();
        large.close();
        assertThat(budget.lease(RequestLane.PANEL).reserve(MEBIBYTE)).isTrue();
    }

    @Test
    void aLargeSaveOnASmallServerWaitsForOtherPanelRequests() throws Exception {
        MemoryBudget small = new MemoryBudget(MemoryBudget.capacityFor(SMALL_SERVER_HEAP));
        MemoryLease other = small.lease(RequestLane.PANEL);
        assertThat(other.reserve(MEBIBYTE)).isTrue();
        try (ExecutorService server = Executors.newVirtualThreadPerTaskExecutor()) {
            CountDownLatch started = new CountDownLatch(1);
            Future<Boolean> save = server.submit(() -> {
                started.countDown();
                return small.lease(RequestLane.PANEL).reserve(small.shareOf(RequestLane.PANEL) * 2);
            });
            started.await();
            TimeUnit.MILLISECONDS.sleep(100);
            other.close();

            assertThat(save.get()).isTrue();
        }
    }

    @Test
    void aStrangerNeverWaitsForMemory() {
        MemoryBudget patient = new MemoryBudget(CAPACITY, Duration.ofDays(1));
        assertThat(patient.lease(RequestLane.PUBLIC).reserve(CAPACITY)).isTrue();

        assertThat(patient.lease(RequestLane.PUBLIC).reserve(MEBIBYTE)).isFalse();
    }

    @Test
    void aReservationAheadOfSignInNeverWaits() {
        MemoryBudget patient = new MemoryBudget(CAPACITY, Duration.ofDays(1));
        assertThat(patient.lease(RequestLane.PANEL).reserve(CAPACITY)).isTrue();

        assertThat(patient.lease(RequestLane.PANEL).reserveAtOnce(MEBIBYTE)).isFalse();
    }

    @Test
    void everythingIsGivenBack() {
        for (RequestLane lane : RequestLane.values()) {
            try (MemoryLease lease = budget.lease(lane)) {
                lease.reserve(MemoryLease.ALWAYS_GRANTED);
                lease.reserve(2 * MEBIBYTE);
                lease.reserve(CAPACITY * 2);
                lease.reserveRegardless(MEBIBYTE);
            }
        }

        assertThat(budget.used()).isZero();
    }
}
