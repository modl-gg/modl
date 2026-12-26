package gg.modl.backend.realtime.transport;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import gg.modl.backend.realtime.config.RealtimeProperties;
import gg.modl.backend.realtime.state.RealtimeConnectionState;
import gg.modl.backend.realtime.support.RealtimeSockets;
import gg.modl.backend.realtime.support.RealtimeTestGraph;
import gg.modl.proto.modl.v1.RealtimeCloseCode;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.web.socket.BinaryMessage;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.WebSocketSession;

class RealtimeOutboundCloseTest {
    private static final int FIRST_APPLICATION_CLOSE_CODE = 4000;
    private static final int LAST_APPLICATION_CLOSE_CODE = 4999;

    @Test
    void everyCloseReasonHasItsOwnApplicationCloseCode() {
        Set<Integer> codes = new HashSet<>();
        for (RealtimeCloseCode code : RealtimeCloseCode.values()) {
            if (code == RealtimeCloseCode.REALTIME_CLOSE_CODE_UNSPECIFIED || code == RealtimeCloseCode.UNRECOGNIZED) {
                continue;
            }
            assertTrue(code.getNumber() >= FIRST_APPLICATION_CLOSE_CODE && code.getNumber() <= LAST_APPLICATION_CLOSE_CODE,
                code + " is outside the application close code range");
            assertTrue(codes.add(code.getNumber()), code + " reuses a close code");
            assertEquals(code.getNumber(), RealtimeCloseStatuses.of(code, "reason").getCode());
        }
    }

    @Test
    void theBoundedOutboundPoolQueuesWorkWhileEveryWorkerIsBusyAndRejectsOnlyAFullQueue() throws Exception {
        ExecutorService workers = RealtimeOutboundExecutor.boundedWorkers(1, 1);
        RealtimeOutboundExecutor executor = new RealtimeOutboundExecutor(workers, Runnable::run);
        CountDownLatch release = new CountDownLatch(1);
        CountDownLatch started = new CountDownLatch(1);
        try {
            assertTrue(executor.tryExecute(() -> {
                started.countDown();
                awaitQuietly(release);
            }));
            started.await();

            assertTrue(executor.tryExecute(() -> { }));
            assertFalse(executor.tryExecute(() -> { }));
        } finally {
            release.countDown();
            executor.shutdown();
        }
    }

    @Test
    void aBurstOfDrainsLargerThanTheWorkerCountIsQueuedInsteadOfRejected() throws Exception {
        int drains = 50;
        ExecutorService workers = RealtimeOutboundExecutor.boundedWorkers(2, 100);
        RealtimeOutboundExecutor executor = new RealtimeOutboundExecutor(workers, Runnable::run);
        CountDownLatch release = new CountDownLatch(1);
        CountDownLatch finished = new CountDownLatch(drains);
        try {
            for (int index = 0; index < drains; index++) {
                assertTrue(executor.tryExecute(() -> {
                    awaitQuietly(release);
                    finished.countDown();
                }));
            }
            release.countDown();
            assertTrue(finished.await(10, TimeUnit.SECONDS));
        } finally {
            release.countDown();
            executor.shutdown();
        }
    }

    @Test
    void aConnectionThatFindsNoFreeOutboundWorkerIsClosedAsOverloadedOnceOffTheCallerThread() throws Exception {
        List<Runnable> closes = new ArrayList<>();
        RealtimeTestGraph graph = RealtimeTestGraph.create(new RealtimeProperties(), Clock.systemUTC(),
            new RealtimeOutboundExecutor(task -> {
                throw new RejectedExecutionException("saturated");
            }, closes::add));
        RealtimeSessionOperations operations = graph.operations();
        WebSocketSession session = RealtimeSockets.open("overloaded");
        RealtimeConnectionState state = graph.registry().register(session);

        assertFalse(operations.deliver(session, state, message()));
        assertFalse(operations.deliver(session, state, message()));

        verify(session, never()).close(any(CloseStatus.class));
        assertTrue(state.isClosing());
        assertEquals(1, closes.size());
        closes.getFirst().run();
        verify(session).close(RealtimeSessionOperations.OVERLOADED);
        assertEquals(RealtimeCloseCode.REALTIME_CLOSE_CODE_OVERLOADED.getNumber(), RealtimeSessionOperations.OVERLOADED.getCode());
    }

    @Test
    void sendThenCloseOnAFullOutboxClosesOnceOffTheCallerThread() throws Exception {
        RealtimeProperties properties = new RealtimeProperties();
        properties.setOutboxMaxMessages(1);
        List<Runnable> scheduled = new ArrayList<>();
        RealtimeTestGraph graph = RealtimeTestGraph.create(properties, Clock.systemUTC(),
            new RealtimeOutboundExecutor(scheduled::add, scheduled::add));
        RealtimeSessionOperations operations = graph.operations();
        WebSocketSession session = RealtimeSockets.open("full-outbox");
        RealtimeConnectionState state = graph.registry().register(session);
        CloseStatus requested = RealtimeCloseStatuses.of(RealtimeCloseCode.REALTIME_CLOSE_CODE_PROTOCOL_VIOLATION, "bad frame");

        assertTrue(operations.deliver(session, state, message()));
        operations.sendThenClose(session, state, message(), requested, "error");

        verify(session, never()).close(any(CloseStatus.class));
        for (Runnable task : new ArrayList<>(scheduled)) {
            task.run();
        }
        verify(session, times(1)).close(any(CloseStatus.class));
        verify(session).close(RealtimeSessionOperations.SLOW_CONSUMER);
    }

    @Test
    void theFirstDecidedCloseCodeIsKeptWhenAnotherCloseRunsBeforeIt() throws Exception {
        RealtimeProperties properties = new RealtimeProperties();
        properties.setOutboxMaxMessages(1);
        List<Runnable> scheduled = new ArrayList<>();
        RealtimeTestGraph graph = RealtimeTestGraph.create(properties, Clock.systemUTC(),
            new RealtimeOutboundExecutor(scheduled::add, scheduled::add));
        RealtimeSessionOperations operations = graph.operations();
        WebSocketSession session = RealtimeSockets.open("full-then-timed-out");
        RealtimeConnectionState state = graph.registry().register(session);

        assertTrue(operations.deliver(session, state, message()));
        assertFalse(operations.deliver(session, state, message()));
        operations.requestClose(session, state, RealtimeSessionOperations.OVERLOADED, "later");

        verify(session).close(RealtimeSessionOperations.SLOW_CONSUMER);
    }

    private static BinaryMessage message() {
        return new BinaryMessage(Arrays.copyOf(new byte[] {1}, 16));
    }

    private static void awaitQuietly(CountDownLatch latch) {
        try {
            latch.await();
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }
}
