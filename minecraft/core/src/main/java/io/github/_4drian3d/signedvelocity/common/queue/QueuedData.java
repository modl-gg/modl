package io.github._4drian3d.signedvelocity.common.queue;

import io.github._4drian3d.signedvelocity.shared.PropertyHolder;
import io.github._4drian3d.signedvelocity.shared.SignedConstants;
import org.jspecify.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Consumer;

public final class QueuedData implements AutoCloseable {
    static final int MAX_QUEUED_RESULTS = 32;
    static final int MAX_UNANSWERED_KEYS = 32;
    static final int MAX_RECEIVED_KEYS = 32;

    private static final int timeout = PropertyHolder.readInt("io.github._4drian3d.signedvelocity.timeout", 20);
    private static final long WAIT_GRACE_MILLIS = 50L;
    private static final QueuedData CLOSED_DATA = new QueuedData(null, timeout, false, true);

    private final Object lock = new Object();
    private final Deque<SignedResult> results = new ArrayDeque<>();
    private final List<PendingResult> waiters = new ArrayList<>();
    private final Deque<String> unansweredKeys = new ArrayDeque<>();
    private final Deque<String> receivedKeys = new ArrayDeque<>();
    private final @Nullable ScheduledExecutorService timeoutExecutor;
    private final int timeoutMillis;
    private final boolean shutdownExecutor;
    private boolean closed;

    public QueuedData() {
        this(createTimeoutExecutor(), timeout, true, false);
    }

    QueuedData(final ScheduledExecutorService timeoutExecutor, final int timeoutMillis) {
        this(timeoutExecutor, timeoutMillis, false, false);
    }

    private QueuedData(
            final @Nullable ScheduledExecutorService timeoutExecutor,
            final int timeoutMillis,
            final boolean shutdownExecutor,
            final boolean closed
    ) {
        this.timeoutExecutor = timeoutExecutor;
        this.timeoutMillis = timeoutMillis;
        this.shutdownExecutor = shutdownExecutor;
        this.closed = closed;
    }

    public void complete(final SignedResult result) {
        final List<PendingResult> answered = new ArrayList<>();
        synchronized (lock) {
            if (closed || settlesUnansweredKey(result)) {
                return;
            }
            boolean consumed = false;
            final Iterator<PendingResult> iterator = waiters.iterator();
            while (!consumed && iterator.hasNext()) {
                final PendingResult pending = iterator.next();
                if (result.answers(pending.key)) {
                    iterator.remove();
                    answered.add(pending);
                    consumed = pending.advance;
                }
            }
            if (!consumed) {
                store(result);
            }
        }
        for (final PendingResult pending : answered) {
            pending.complete(result);
        }
    }

    public void received(final String key) {
        synchronized (lock) {
            if (closed) {
                return;
            }
            receivedKeys.addLast(key);
            while (receivedKeys.size() > MAX_RECEIVED_KEYS) {
                receivedKeys.removeFirst();
            }
        }
    }

    public void withdrawLatestReceived() {
        synchronized (lock) {
            receivedKeys.pollLast();
        }
    }

    public CompletableFuture<SignedResult> nextEventResult(final String eventKey) {
        final String claimed;
        final boolean pendingVerdictCancels;
        synchronized (lock) {
            final int position = positionOfReceived(eventKey);
            if (position >= 0 || receivedKeys.isEmpty()) {
                for (int i = 0; i <= position; i++) {
                    receivedKeys.removeFirst();
                }
                claimed = null;
                pendingVerdictCancels = false;
            } else {
                claimed = receivedKeys.removeFirst();
                pendingVerdictCancels = aPendingVerdictCancels();
            }
        }
        if (claimed == null) {
            return take(eventKey, true);
        }
        return take(claimed, true).thenApply(result -> guessed(result, eventKey, pendingVerdictCancels));
    }

    public void acceptEventResult(final String eventKey, final Consumer<SignedResult> consumer) {
        consumer.accept(awaitResult(nextEventResult(eventKey)));
    }

    private boolean aPendingVerdictCancels() {
        for (final SignedResult queued : results) {
            if (queued.cancelled() && answersAReceivedKey(queued)) {
                return true;
            }
        }
        return false;
    }

    private boolean answersAReceivedKey(final SignedResult result) {
        for (final String received : receivedKeys) {
            if (result.answers(received)) {
                return true;
            }
        }
        return false;
    }

    private static SignedResult guessed(final SignedResult claimed, final String eventKey,
                                        final boolean pendingVerdictCancels) {
        if (pendingVerdictCancels || claimed.cancelled()) {
            return SignedResult.cancel();
        }
        final String modified = claimed.toModify();
        if (modified != null && SignedConstants.verdictKey(modified).equals(eventKey)) {
            return claimed;
        }
        return SignedResult.allowed();
    }

    private int positionOfReceived(final String key) {
        int position = 0;
        for (final String received : receivedKeys) {
            if (received.equals(key)) {
                return position;
            }
            position++;
        }
        return -1;
    }

    public CompletableFuture<SignedResult> nextResult(final String key) {
        return take(key, true);
    }

    public CompletableFuture<SignedResult> nextResultWithoutAdvance(final String key) {
        return take(key, false);
    }

    public void acceptNextResult(final String key, final Consumer<SignedResult> consumer) {
        consumer.accept(awaitResult(nextResult(key)));
    }

    public void acceptNextResultWithoutAdvance(final String key, final Consumer<SignedResult> consumer) {
        consumer.accept(awaitResult(nextResultWithoutAdvance(key)));
    }

    private CompletableFuture<SignedResult> take(final String key, final boolean advance) {
        final PendingResult pending;
        synchronized (lock) {
            if (closed) {
                return CompletableFuture.completedFuture(SignedResult.allowed());
            }
            final SignedResult queued = takeQueued(key, advance);
            if (queued != null) {
                return CompletableFuture.completedFuture(queued);
            }
            pending = new PendingResult(key, advance);
            waiters.add(pending);
        }
        scheduleExpiry(pending);
        return pending.future;
    }

    private @Nullable SignedResult takeQueued(final String key, final boolean advance) {
        int older = 0;
        SignedResult match = null;
        for (final SignedResult queued : results) {
            if (queued.answers(key)) {
                match = queued;
                break;
            }
            older++;
        }
        if (match == null) {
            return null;
        }
        for (int i = 0; i < older; i++) {
            results.removeFirst();
        }
        if (advance) {
            results.removeFirst();
        }
        return match;
    }

    private boolean settlesUnansweredKey(final SignedResult result) {
        final Iterator<String> iterator = unansweredKeys.iterator();
        while (iterator.hasNext()) {
            if (result.answers(iterator.next())) {
                iterator.remove();
                return true;
            }
        }
        return false;
    }

    private void store(final SignedResult result) {
        results.addLast(result);
        while (results.size() > MAX_QUEUED_RESULTS) {
            results.removeFirst();
        }
    }

    private void rememberUnanswered(final String key) {
        unansweredKeys.addLast(key);
        while (unansweredKeys.size() > MAX_UNANSWERED_KEYS) {
            unansweredKeys.removeFirst();
        }
    }

    private void scheduleExpiry(final PendingResult pending) {
        final ScheduledExecutorService executor = timeoutExecutor;
        if (executor == null) {
            withdraw(pending);
            return;
        }
        try {
            pending.timeoutTask(executor.schedule(() -> expire(pending), timeoutMillis, TimeUnit.MILLISECONDS));
        } catch (RejectedExecutionException exception) {
            withdraw(pending);
        }
    }

    private void expire(final PendingResult pending) {
        synchronized (lock) {
            if (!waiters.remove(pending)) {
                return;
            }
            if (pending.advance) {
                rememberUnanswered(pending.key);
            }
        }
        pending.complete(SignedResult.allowed());
    }

    private void withdraw(final PendingResult pending) {
        synchronized (lock) {
            if (!waiters.remove(pending)) {
                return;
            }
        }
        pending.complete(SignedResult.allowed());
    }

    private SignedResult awaitResult(final CompletableFuture<SignedResult> future) {
        try {
            return future.get(timeoutMillis + WAIT_GRACE_MILLIS, TimeUnit.MILLISECONDS);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            return SignedResult.allowed();
        } catch (ExecutionException | TimeoutException exception) {
            return SignedResult.allowed();
        }
    }

    int pendingWaiters() {
        synchronized (lock) {
            return waiters.size();
        }
    }

    int queuedResults() {
        synchronized (lock) {
            return results.size();
        }
    }

    int receivedKeys() {
        synchronized (lock) {
            return receivedKeys.size();
        }
    }

    @Override
    public void close() {
        final List<PendingResult> released;
        synchronized (lock) {
            closed = true;
            results.clear();
            unansweredKeys.clear();
            receivedKeys.clear();
            released = new ArrayList<>(waiters);
            waiters.clear();
        }
        for (final PendingResult pending : released) {
            pending.complete(SignedResult.allowed());
        }

        final ScheduledExecutorService executor = timeoutExecutor;
        if (shutdownExecutor && executor != null) {
            executor.shutdownNow();
        }
    }

    static QueuedData closedData() {
        return CLOSED_DATA;
    }

    static int timeoutMillis() {
        return timeout;
    }

    static ScheduledExecutorService createTimeoutExecutor() {
        return Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "SignedVelocity-Timeout");
            t.setDaemon(true);
            return t;
        });
    }

    private static final class PendingResult {
        private final CompletableFuture<SignedResult> future = new CompletableFuture<>();
        private final String key;
        private final boolean advance;
        private volatile @Nullable ScheduledFuture<?> timeoutTask;

        private PendingResult(final String key, final boolean advance) {
            this.key = key;
            this.advance = advance;
        }

        private void timeoutTask(final ScheduledFuture<?> timeoutTask) {
            this.timeoutTask = timeoutTask;
            if (future.isDone()) {
                timeoutTask.cancel(false);
            }
        }

        private void complete(final SignedResult result) {
            if (future.complete(result)) {
                final ScheduledFuture<?> task = timeoutTask;
                if (task != null) {
                    task.cancel(false);
                }
            }
        }
    }
}
