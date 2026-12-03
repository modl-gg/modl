package io.github._4drian3d.signedvelocity.common.queue;

import io.github._4drian3d.signedvelocity.shared.SignedConstants;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Delayed;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.RunnableScheduledFuture;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class QueuedDataTest {
    private static final String KEY = SignedConstants.verdictKey("hello");
    private static final String OTHER_KEY = SignedConstants.verdictKey("/spawn");

    @Test
    void acceptNextResultAppliesResultOnWaitingThread() throws Exception {
        QueuedData data = new QueuedData(new TestScheduler(), 10_000);
        AtomicReference<Thread> waitingThread = new AtomicReference<>();
        AtomicReference<Thread> applyingThread = new AtomicReference<>();
        AtomicReference<SignedResult> delivered = new AtomicReference<>();

        Thread listenerThread = new Thread(() -> {
            waitingThread.set(Thread.currentThread());
            data.acceptNextResult(KEY, result -> {
                applyingThread.set(Thread.currentThread());
                delivered.set(result);
            });
        }, "listener-thread");

        listenerThread.start();
        awaitPendingWaiters(data, 1);

        data.complete(SignedResult.cancel());
        listenerThread.join(5_000L);

        assertFalse(listenerThread.isAlive());
        assertSame(SignedResult.cancel(), delivered.get());
        assertSame(waitingThread.get(), applyingThread.get());
    }

    @Test
    void completeCancelsPendingTimeoutTask() throws Exception {
        TestScheduler scheduler = new TestScheduler();
        QueuedData data = new QueuedData(scheduler, 20);

        Future<SignedResult> future = data.nextResult(KEY);
        ScheduledTask timeout = scheduler.onlyTask();

        data.complete(SignedResult.cancel());

        assertSame(SignedResult.cancel(), future.get(1, TimeUnit.SECONDS));
        assertTrue(timeout.isCancelled());
        assertEquals(0, data.pendingWaiters());
    }

    @Test
    void theLateVerdictOfATimedOutEventDoesNotReachTheNextEvent() throws Exception {
        TestScheduler scheduler = new TestScheduler();
        QueuedData data = new QueuedData(scheduler, 20);

        Future<SignedResult> timedOut = data.nextResult(KEY);
        scheduler.onlyTask().run();

        assertSame(SignedResult.allowed(), timedOut.get(1, TimeUnit.SECONDS));
        assertEquals(0, data.pendingWaiters());

        data.complete(SignedResult.allowed().forKey(KEY));
        data.complete(SignedResult.cancel().forKey(OTHER_KEY));

        assertEquals(1, data.queuedResults());
        SignedResult next = data.nextResult(OTHER_KEY).get(1, TimeUnit.SECONDS);
        assertTrue(next.cancelled());
        assertEquals(OTHER_KEY, next.key());
        assertEquals(0, data.queuedResults());
    }

    @Test
    void aLateVerdictArrivingWhileTheNextEventWaitsIsNotHandedToIt() throws Exception {
        TestScheduler scheduler = new TestScheduler();
        QueuedData data = new QueuedData(scheduler, 20);

        Future<SignedResult> timedOut = data.nextResult(KEY);
        scheduler.onlyTask().run();
        assertSame(SignedResult.allowed(), timedOut.get(1, TimeUnit.SECONDS));

        Future<SignedResult> next = data.nextResult(OTHER_KEY);
        data.complete(SignedResult.allowed().forKey(KEY));
        assertFalse(next.isDone());

        data.complete(SignedResult.cancel().forKey(OTHER_KEY));
        assertTrue(next.get(1, TimeUnit.SECONDS).cancelled());
        assertEquals(0, data.queuedResults());
    }

    @Test
    void theVerdictOfAMessageThatNeverFiredIsDiscarded() throws Exception {
        QueuedData data = new QueuedData(new TestScheduler(), 20);

        data.complete(SignedResult.cancel().forKey(KEY));
        data.complete(SignedResult.modify("clean").forKey(OTHER_KEY));

        SignedResult next = data.nextResult(OTHER_KEY).get(1, TimeUnit.SECONDS);

        assertEquals("clean", next.toModify());
        assertEquals(0, data.queuedResults());
    }

    @Test
    void aNewerVerdictStaysQueuedWhileAnOlderEventWaits() throws Exception {
        TestScheduler scheduler = new TestScheduler();
        QueuedData data = new QueuedData(scheduler, 20);

        Future<SignedResult> older = data.nextResult(KEY);
        data.complete(SignedResult.cancel().forKey(OTHER_KEY));

        assertFalse(older.isDone());
        assertEquals(1, data.queuedResults());

        data.complete(SignedResult.modify("fixed").forKey(KEY));

        assertEquals("fixed", older.get(1, TimeUnit.SECONDS).toModify());
        Future<SignedResult> newer = data.nextResult(OTHER_KEY);
        assertTrue(newer.isDone());
        assertTrue(newer.get().cancelled());
    }

    @Test
    void unkeyedVerdictsFromAnOlderProxyFollowArrivalOrder() throws Exception {
        QueuedData data = new QueuedData(new TestScheduler(), 20);

        data.complete(SignedResult.cancel());
        data.complete(SignedResult.modify("second"));

        assertTrue(data.nextResult(KEY).get(1, TimeUnit.SECONDS).cancelled());
        assertEquals("second", data.nextResult(OTHER_KEY).get(1, TimeUnit.SECONDS).toModify());
    }

    @Test
    void queuedVerdictsAreBounded() {
        QueuedData data = new QueuedData(new TestScheduler(), 20);

        for (int i = 0; i < QueuedData.MAX_QUEUED_RESULTS + 8; i++) {
            data.complete(SignedResult.allowed().forKey(SignedConstants.verdictKey("message " + i)));
        }

        assertEquals(QueuedData.MAX_QUEUED_RESULTS, data.queuedResults());
    }

    @Test
    void aVerdictStoredBeforeAWaiterRegistersIsNotOvertakenByALaterOne() throws Exception {
        QueuedData data = new QueuedData(new TestScheduler(), 20);
        SignedResult first = SignedResult.modify("first").forKey(KEY);
        SignedResult second = SignedResult.modify("second").forKey(KEY);

        data.complete(first);
        Future<SignedResult> firstEvent = data.nextResult(KEY);
        Future<SignedResult> secondEvent = data.nextResult(KEY);
        data.complete(second);

        assertSame(first, firstEvent.get(1, TimeUnit.SECONDS));
        assertSame(second, secondEvent.get(1, TimeUnit.SECONDS));
    }

    @Test
    void oneProducerAndOneConsumerKeepVerdictOrder() throws Exception {
        QueuedData data = new QueuedData(new TestScheduler(), 10_000);
        int messages = 2_000;
        Semaphore requested = new Semaphore(0);
        List<String> applied = Collections.synchronizedList(new ArrayList<>());

        Thread producer = new Thread(() -> {
            for (int i = 0; i < messages; i++) {
                requested.acquireUninterruptibly();
                data.complete(SignedResult.modify(String.valueOf(i)).forKey(SignedConstants.verdictKey("message " + i)));
            }
        }, "verdict-producer");
        producer.start();

        for (int i = 0; i < messages; i++) {
            requested.release();
            data.acceptNextResult(SignedConstants.verdictKey("message " + i), result -> applied.add(result.toModify()));
        }
        producer.join(10_000L);

        List<String> expected = IntStream.range(0, messages).mapToObj(String::valueOf).collect(Collectors.toList());
        assertEquals(expected, applied);
    }

    @Test
    void dataFromReturnsSingleQueuedDataForConcurrentCallers() throws Exception {
        SignedQueue queue = new SignedQueue(new TestScheduler(), 20);
        UUID uuid = UUID.randomUUID();
        ExecutorService executor = Executors.newFixedThreadPool(8);
        CountDownLatch start = new CountDownLatch(1);
        List<Callable<QueuedData>> calls = IntStream.range(0, 64)
                .mapToObj(ignored -> (Callable<QueuedData>) () -> {
                    assertTrue(start.await(1, TimeUnit.SECONDS));
                    return queue.dataFrom(uuid);
                })
                .collect(Collectors.toList());

        List<Future<QueuedData>> futures = calls.stream()
                .map(executor::submit)
                .collect(Collectors.toList());
        start.countDown();

        Set<QueuedData> results = futures.stream()
                .map(QueuedDataTest::getUnchecked)
                .collect(Collectors.toSet());

        executor.shutdownNow();
        assertEquals(1, results.size());
    }

    @Test
    void closingQueuedDataCompletesPendingWaitersWithAllowedAndClearsState() throws Exception {
        TestScheduler scheduler = new TestScheduler();
        QueuedData data = new QueuedData(scheduler, 20);

        Future<SignedResult> future = data.nextResult(KEY);
        ScheduledTask timeout = scheduler.onlyTask();

        data.close();

        assertSame(SignedResult.allowed(), future.get(1, TimeUnit.SECONDS));
        assertTrue(timeout.isCancelled());
        assertEquals(0, data.pendingWaiters());
        assertSame(SignedResult.allowed(), data.nextResult(KEY).get(1, TimeUnit.SECONDS));
    }

    @Test
    void closingSignedQueueClosesAllQueuedDataAndClearsMap() throws Exception {
        TestScheduler scheduler = new TestScheduler();
        SignedQueue queue = new SignedQueue(scheduler, 20);
        UUID uuid = UUID.randomUUID();
        QueuedData data = queue.dataFrom(uuid);
        Future<SignedResult> future = data.nextResult(KEY);

        queue.close();

        assertSame(SignedResult.allowed(), future.get(1, TimeUnit.SECONDS));
        assertEquals(0, data.pendingWaiters());
        assertEquals(0, queue.queuedDataCount());
        assertSame(SignedResult.allowed(), queue.dataFrom(uuid).nextResult(KEY).get(1, TimeUnit.SECONDS));
    }

    @Test
    void aVerdictDeliveredAfterTheSessionEndedLeavesNoEntry() {
        SignedQueue queue = new SignedQueue(new TestScheduler(), 20);
        UUID uuid = UUID.randomUUID();
        queue.open(uuid);

        queue.removeData(uuid);

        assertFalse(queue.deliver(uuid, SignedResult.cancel().forKey(KEY)));
        assertEquals(0, queue.queuedDataCount());
    }

    @Test
    void aVerdictForAPlayerWithoutASessionIsDropped() {
        SignedQueue queue = new SignedQueue(new TestScheduler(), 20);

        assertFalse(queue.deliver(UUID.randomUUID(), SignedResult.cancel()));
        assertEquals(0, queue.queuedDataCount());
    }

    @Test
    void endingTheSessionReleasesAWaitingEventAtOnce() {
        SignedQueue queue = new SignedQueue(new TestScheduler(), 20);
        UUID uuid = UUID.randomUUID();
        queue.open(uuid);
        Future<SignedResult> waiting = queue.dataFrom(uuid).nextResult(KEY);

        queue.removeData(uuid);

        assertTrue(waiting.isDone());
        assertSame(SignedResult.allowed(), getResult(waiting));
    }

    @Test
    void aVerdictDeliveredToAnOpenSessionReachesTheWaitingEvent() {
        SignedQueue queue = new SignedQueue(new TestScheduler(), 20);
        UUID uuid = UUID.randomUUID();
        queue.open(uuid);
        Future<SignedResult> waiting = queue.dataFrom(uuid).nextResult(KEY);

        assertTrue(queue.deliver(uuid, SignedResult.cancel().forKey(KEY)));

        assertTrue(getResult(waiting).cancelled());
    }

    @Test
    void completeSatisfiesAdvancingWaiterEvenWhenNonAdvancingWaiterIsAheadInQueue() throws Exception {
        TestScheduler scheduler = new TestScheduler();
        QueuedData data = new QueuedData(scheduler, 20);

        Future<SignedResult> peek = data.nextResultWithoutAdvance(KEY);
        Future<SignedResult> consume = data.nextResult(KEY);
        assertEquals(2, data.pendingWaiters());

        data.complete(SignedResult.cancel());

        assertSame(SignedResult.cancel(), peek.get(1, TimeUnit.SECONDS));
        assertSame(SignedResult.cancel(), consume.get(1, TimeUnit.SECONDS));
        assertEquals(0, data.pendingWaiters());
        assertFalse(data.nextResult(KEY).isDone());
        assertEquals(1, data.pendingWaiters());
    }

    @Test
    void singleAdvancingWaiterReceivesVerdictWithNoShiftByOne() throws Exception {
        TestScheduler scheduler = new TestScheduler();
        QueuedData data = new QueuedData(scheduler, 20);

        Future<SignedResult> consume = data.nextResult(KEY);
        data.complete(SignedResult.cancel());

        assertSame(SignedResult.cancel(), consume.get(1, TimeUnit.SECONDS));
        assertEquals(0, data.pendingWaiters());
        assertFalse(data.nextResult(KEY).isDone());
        assertEquals(1, data.pendingWaiters());
    }

    @Test
    void nonAdvancingPeekLeavesResultForFollowingAdvancingRead() throws Exception {
        TestScheduler scheduler = new TestScheduler();
        QueuedData data = new QueuedData(scheduler, 20);

        Future<SignedResult> peek = data.nextResultWithoutAdvance(KEY);
        SignedResult modify = SignedResult.modify("x").forKey(KEY);
        data.complete(modify);

        assertSame(modify, peek.get(1, TimeUnit.SECONDS));
        assertSame(modify, data.nextResult(KEY).get(1, TimeUnit.SECONDS));
    }

    @Test
    void cancelledMessageStillAdvancesQueueSoNextMessageGetsItsOwnVerdict() {
        QueuedData data = new QueuedData(new TestScheduler(), 20);
        data.complete(SignedResult.cancel());
        SignedResult clean = SignedResult.modify("clean text");
        data.complete(clean);

        data.acceptNextResult(KEY, result -> { });

        AtomicReference<SignedResult> applied = new AtomicReference<>();
        data.acceptNextResult(KEY, applied::set);
        assertEquals("clean text", applied.get().toModify());
        assertEquals(0, data.pendingWaiters());
    }

    @Test
    void aDecoratedMessageStillReceivesTheCancelThatPrecededIt() throws Exception {
        QueuedData data = new QueuedData(new TestScheduler(), 20);
        data.received(KEY);
        data.complete(SignedResult.cancel().forKey(KEY));

        Future<SignedResult> verdict = data.nextEventResult(SignedConstants.verdictKey("hello :)"));

        assertTrue(verdict.isDone());
        assertTrue(verdict.get().cancelled());
        assertEquals(0, data.receivedKeys());
    }

    @Test
    void aRewrittenCommandStillReceivesTheCancelThatPrecededIt() throws Exception {
        QueuedData data = new QueuedData(new TestScheduler(), 20);
        data.received(OTHER_KEY);
        data.complete(SignedResult.cancel().forKey(OTHER_KEY));

        assertTrue(data.nextEventResult(SignedConstants.verdictKey("/essentials:spawn")).get(1, TimeUnit.SECONDS).cancelled());
    }

    @Test
    void aModifiedMessageTakesItsVerdictWithoutWaitingOrLeavingItQueued() throws Exception {
        TestScheduler scheduler = new TestScheduler();
        QueuedData data = new QueuedData(scheduler, 20);
        data.received(KEY);
        data.complete(SignedResult.modify("clean").forKey(KEY));

        assertEquals("clean", data.nextResultWithoutAdvance(KEY).get(1, TimeUnit.SECONDS).toModify());
        Future<SignedResult> chat = data.nextEventResult(SignedConstants.verdictKey("clean"));

        assertTrue(chat.isDone());
        assertEquals("clean", chat.get().toModify());
        assertEquals(0, data.queuedResults());
        assertEquals(0, data.pendingWaiters());
        assertTrue(scheduler.tasks.isEmpty());
    }

    @Test
    void aRewrittenEventNeverTakesTheModificationOfAnotherText() throws Exception {
        QueuedData data = new QueuedData(new TestScheduler(), 20);
        data.received(OTHER_KEY);
        data.complete(SignedResult.modify("/spawn world").forKey(OTHER_KEY));

        SignedResult verdict = data.nextEventResult(SignedConstants.verdictKey("/essentials:spawn")).get(1, TimeUnit.SECONDS);

        assertSame(SignedResult.allowed(), verdict);
    }

    @Test
    void aStaleAllowedKeyCannotReleaseARewrittenEventWhoseVerdictCancels() throws Exception {
        QueuedData data = new QueuedData(new TestScheduler(), 20);
        data.received(OTHER_KEY);
        data.complete(SignedResult.allowed().forKey(OTHER_KEY));
        String muted = SignedConstants.verdictKey("/msg friend hi");
        data.complete(SignedResult.cancel().forKey(muted));
        data.received(muted);

        assertTrue(data.nextEventResult(SignedConstants.verdictKey("/essentials:msg friend hi")).get(1, TimeUnit.SECONDS).cancelled());
    }

    @Test
    void aStaleCancelKeyCancelsARewrittenAllowedEvent() throws Exception {
        QueuedData data = new QueuedData(new TestScheduler(), 20);
        data.received(OTHER_KEY);
        data.complete(SignedResult.cancel().forKey(OTHER_KEY));
        String allowed = SignedConstants.verdictKey("/home");
        data.complete(SignedResult.allowed().forKey(allowed));
        data.received(allowed);

        assertTrue(data.nextEventResult(SignedConstants.verdictKey("/essentials:home")).get(1, TimeUnit.SECONDS).cancelled());
    }

    @Test
    void queuedPacketsKeepTheirOwnVerdictsWhenTheFirstEventIsRewritten() throws Exception {
        QueuedData data = new QueuedData(new TestScheduler(), 20);
        String first = SignedConstants.verdictKey("/m friend hi");
        String second = SignedConstants.verdictKey("/m friend again");
        data.complete(SignedResult.allowed().forKey(first));
        data.received(first);
        data.complete(SignedResult.cancel().forKey(second));
        data.received(second);

        assertTrue(data.nextEventResult(SignedConstants.verdictKey("/msg friend hi")).get(1, TimeUnit.SECONDS).cancelled());
        assertTrue(data.nextEventResult(SignedConstants.verdictKey("/msg friend again")).get(1, TimeUnit.SECONDS).cancelled());
        assertEquals(0, data.receivedKeys());
    }

    @Test
    void theReceivedKeyOfTheEventWinsAndOlderReceivedKeysAreDropped() throws Exception {
        QueuedData data = new QueuedData(new TestScheduler(), 20);
        data.received(OTHER_KEY);
        data.complete(SignedResult.cancel().forKey(OTHER_KEY));
        data.received(KEY);
        data.complete(SignedResult.modify("hi").forKey(KEY));

        assertEquals("hi", data.nextEventResult(KEY).get(1, TimeUnit.SECONDS).toModify());
        assertEquals(0, data.receivedKeys());
    }

    @Test
    void withoutAReceivedKeyTheEventKeyIsUsed() throws Exception {
        QueuedData data = new QueuedData(new TestScheduler(), 20);
        data.complete(SignedResult.modify("hi").forKey(KEY));

        assertEquals("hi", data.nextEventResult(KEY).get(1, TimeUnit.SECONDS).toModify());
    }

    @Test
    void aWithdrawnPacketLeavesNoKeyForLaterEvents() throws Exception {
        QueuedData data = new QueuedData(new TestScheduler(), 20);
        data.complete(SignedResult.cancel().forKey(OTHER_KEY));
        data.received(OTHER_KEY);
        data.withdrawLatestReceived();
        data.complete(SignedResult.allowed().forKey(KEY));
        data.received(KEY);

        assertSame(SignedResult.allowed(), data.nextEventResult(SignedConstants.verdictKey("hello :)")).get(1, TimeUnit.SECONDS));
        assertEquals(0, data.receivedKeys());
        assertEquals(0, data.queuedResults());
    }

    @Test
    void receivedKeysAreBounded() {
        QueuedData data = new QueuedData(new TestScheduler(), 20);

        for (int i = 0; i < QueuedData.MAX_RECEIVED_KEYS + 8; i++) {
            data.received(SignedConstants.verdictKey("message " + i));
        }

        assertEquals(QueuedData.MAX_RECEIVED_KEYS, data.receivedKeys());
    }

    @Test
    void aReceivedKeyForAPlayerWithoutASessionLeavesNoEntry() {
        SignedQueue queue = new SignedQueue(new TestScheduler(), 20);

        queue.received(UUID.randomUUID(), KEY);

        assertEquals(0, queue.queuedDataCount());
    }

    private static void awaitPendingWaiters(QueuedData data, int expected) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (data.pendingWaiters() != expected) {
            assertTrue(System.nanoTime() < deadline);
            Thread.sleep(1L);
        }
    }

    private static SignedResult getResult(Future<SignedResult> future) {
        try {
            return future.get(1, TimeUnit.SECONDS);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new AssertionError(exception);
        } catch (ExecutionException | TimeoutException exception) {
            throw new AssertionError(exception);
        }
    }

    private static QueuedData getUnchecked(Future<QueuedData> future) {
        try {
            return future.get(1, TimeUnit.SECONDS);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new AssertionError(exception);
        } catch (ExecutionException | TimeoutException exception) {
            throw new AssertionError(exception);
        }
    }

    private static final class TestScheduler implements ScheduledExecutorService {
        private final List<ScheduledTask> tasks = new CopyOnWriteArrayList<>();

        ScheduledTask onlyTask() {
            assertEquals(1, tasks.size());
            return tasks.get(0);
        }

        @Override
        public ScheduledFuture<?> schedule(Runnable command, long delay, TimeUnit unit) {
            ScheduledTask task = new ScheduledTask(command);
            tasks.add(task);
            return task;
        }

        @Override
        public <V> ScheduledFuture<V> schedule(Callable<V> callable, long delay, TimeUnit unit) {
            throw new UnsupportedOperationException();
        }

        @Override
        public ScheduledFuture<?> scheduleAtFixedRate(Runnable command, long initialDelay, long period, TimeUnit unit) {
            throw new UnsupportedOperationException();
        }

        @Override
        public ScheduledFuture<?> scheduleWithFixedDelay(Runnable command, long initialDelay, long delay, TimeUnit unit) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void shutdown() {
        }

        @Override
        public List<Runnable> shutdownNow() {
            return Collections.emptyList();
        }

        @Override
        public boolean isShutdown() {
            return false;
        }

        @Override
        public boolean isTerminated() {
            return false;
        }

        @Override
        public boolean awaitTermination(long timeout, TimeUnit unit) {
            return true;
        }

        @Override
        public <T> Future<T> submit(Callable<T> task) {
            throw new UnsupportedOperationException();
        }

        @Override
        public <T> Future<T> submit(Runnable task, T result) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Future<?> submit(Runnable task) {
            throw new UnsupportedOperationException();
        }

        @Override
        public <T> List<Future<T>> invokeAll(Collection<? extends Callable<T>> tasks) {
            throw new UnsupportedOperationException();
        }

        @Override
        public <T> List<Future<T>> invokeAll(Collection<? extends Callable<T>> tasks, long timeout, TimeUnit unit) {
            throw new UnsupportedOperationException();
        }

        @Override
        public <T> T invokeAny(Collection<? extends Callable<T>> tasks) {
            throw new UnsupportedOperationException();
        }

        @Override
        public <T> T invokeAny(Collection<? extends Callable<T>> tasks, long timeout, TimeUnit unit) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void execute(Runnable command) {
            throw new UnsupportedOperationException();
        }
    }

    private static final class ScheduledTask implements RunnableScheduledFuture<Void> {
        private final Runnable command;
        private boolean cancelled;
        private boolean done;

        private ScheduledTask(Runnable command) {
            this.command = command;
        }

        @Override
        public boolean isPeriodic() {
            return false;
        }

        @Override
        public long getDelay(TimeUnit unit) {
            return 0;
        }

        @Override
        public int compareTo(Delayed other) {
            return 0;
        }

        @Override
        public void run() {
            if (!cancelled) {
                command.run();
            }
            done = true;
        }

        @Override
        public boolean cancel(boolean mayInterruptIfRunning) {
            if (done) {
                return false;
            }
            cancelled = true;
            done = true;
            return true;
        }

        @Override
        public boolean isCancelled() {
            return cancelled;
        }

        @Override
        public boolean isDone() {
            return done;
        }

        @Override
        public Void get() {
            return null;
        }

        @Override
        public Void get(long timeout, TimeUnit unit) {
            return null;
        }
    }
}
