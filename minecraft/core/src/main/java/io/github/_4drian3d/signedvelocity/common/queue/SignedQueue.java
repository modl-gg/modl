package io.github._4drian3d.signedvelocity.common.queue;


import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ScheduledExecutorService;

public final class SignedQueue implements AutoCloseable {
    private final Map<UUID, QueuedData> signedResults = new ConcurrentHashMap<>();
    private final ScheduledExecutorService timeoutExecutor;
    private final int timeoutMillis;
    private final boolean shutdownExecutor;
    private volatile boolean closed;

    public SignedQueue() {
        this(QueuedData.createTimeoutExecutor(), QueuedData.timeoutMillis(), true);
    }

    SignedQueue(final ScheduledExecutorService timeoutExecutor, final int timeoutMillis) {
        this(timeoutExecutor, timeoutMillis, false);
    }

    private SignedQueue(
            final ScheduledExecutorService timeoutExecutor,
            final int timeoutMillis,
            final boolean shutdownExecutor
    ) {
        this.timeoutExecutor = timeoutExecutor;
        this.timeoutMillis = timeoutMillis;
        this.shutdownExecutor = shutdownExecutor;
    }

    public synchronized void open(final UUID uuid) {
        if (!closed) {
            signedResults.computeIfAbsent(uuid, ignored -> newData());
        }
    }

    public synchronized QueuedData dataFrom(final UUID uuid) {
        if (closed) {
            return QueuedData.closedData();
        }
        return signedResults.computeIfAbsent(uuid, ignored -> newData());
    }

    public boolean deliver(final UUID uuid, final SignedResult result) {
        final QueuedData data = signedResults.get(uuid);
        if (data == null) {
            return false;
        }
        data.complete(result);
        return true;
    }

    public void received(final UUID uuid, final String key) {
        final QueuedData data = signedResults.get(uuid);
        if (data != null) {
            data.received(key);
        }
    }

    public void withdrawLatestReceived(final UUID uuid) {
        final QueuedData data = signedResults.get(uuid);
        if (data != null) {
            data.withdrawLatestReceived();
        }
    }

    public void removeData(final UUID uuid) {
        final QueuedData removed = this.signedResults.remove(uuid);
        if (removed != null) {
            removed.close();
        }
    }

    private QueuedData newData() {
        return new QueuedData(timeoutExecutor, timeoutMillis);
    }

    @Override
    public synchronized void close() {
        closed = true;
        signedResults.values().forEach(QueuedData::close);
        signedResults.clear();
        if (shutdownExecutor) {
            timeoutExecutor.shutdownNow();
        }
    }

    int queuedDataCount() {
        return signedResults.size();
    }
}
