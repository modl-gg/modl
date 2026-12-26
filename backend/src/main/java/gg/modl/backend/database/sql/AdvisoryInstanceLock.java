package gg.modl.backend.database.sql;

import gg.modl.backend.database.DatabaseDialect;
import gg.modl.backend.infrastructure.logging.OperatorNotice;
import gg.modl.backend.infrastructure.scheduling.RepeatingTasks;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import javax.sql.DataSource;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;

@Slf4j
final class AdvisoryInstanceLock implements InstanceLock {
    record Timing(Duration acquireBudget, Duration acquireRetry, Duration unreachableBudget, Duration heartbeatInterval,
                  boolean announcesWait, Duration releaseWait) {
        private static final Duration HEARTBEAT_INTERVAL = Duration.ofSeconds(10);
        static final Duration UNSEEN_LOSS = HEARTBEAT_INTERVAL.multipliedBy(2)
            .plus(ExternalSessions.LOCK_SOCKET_TIMEOUT.multipliedBy(2))
            .plus(DriverDataSource.DEFAULT_LOGIN_TIMEOUT);
        private static final Duration UNREACHABLE_BUDGET = AdvisoryLockStatements.SESSION_TIMEOUT.minus(UNSEEN_LOSS);
        static final Timing DEFAULT = new Timing(AdvisoryLockStatements.SESSION_TIMEOUT.plus(Duration.ofSeconds(30)),
            Duration.ofSeconds(5), UNREACHABLE_BUDGET, HEARTBEAT_INTERVAL, true, Duration.ofSeconds(5));
    }

    static final String LOST_NOTICE = "modl lost its database lock and stopped serving to protect your data. Restart the server.";
    static final String UNREACHABLE_NOTICE = "modl could not reach its database for {} seconds and stopped serving to protect "
        + "your data. Restart the server once the database answers.";
    static final String WAITING_FOR_HOLDER_NOTICE = "Another modl server is using this database; waiting up to {} seconds for it "
        + "to stop.";
    static final String WAITING_FOR_DATABASE_NOTICE = "modl cannot reach its database ({}); waiting up to {} seconds for it to "
        + "answer.";
    static final String RETAINED_LOST_NOTICE = "The stopped modl server still has open database connections and lost its "
        + "database lock. Restart the server before another modl server uses this database.";

    private enum Mode {
        SERVING,
        RETAINED,
        ENDED
    }

    private sealed interface Attempt {
        record Acquired() implements Attempt {
        }

        record HeldElsewhere() implements Attempt {
        }

        record Undecided() implements Attempt {
        }

        record Unreachable(SQLException failure) implements Attempt {
        }
    }

    private final DatabaseDialect dialect;
    private final DataSource lockConnections;
    private final InstanceFence fence;
    private final OperatorNotice notice;
    private final LockRelease release;
    private final Timing timing;
    private final LockSessionCheck sessionCheck;
    private final ScheduledExecutorService heartbeats;
    private final AtomicBoolean destroyed = new AtomicBoolean();
    private final AtomicReference<Mode> mode = new AtomicReference<>(Mode.SERVING);
    @Nullable
    private AdvisoryLockStatements statements;
    @Nullable
    private LockSession session;
    @Nullable
    private LockHolder ownSession;
    private boolean sessionChecked;
    private long unreachableSinceNanos;

    private AdvisoryInstanceLock(DatabaseDialect dialect, DataSource lockConnections, InstanceFence fence, OperatorNotice notice,
                                 LockRelease release, Timing timing, LockSessionCheck sessionCheck) {
        this.dialect = dialect;
        this.lockConnections = lockConnections;
        this.fence = fence;
        this.notice = notice;
        this.release = release;
        this.timing = timing;
        this.sessionCheck = sessionCheck;
        this.heartbeats = Executors.newSingleThreadScheduledExecutor(task -> {
            Thread thread = new Thread(task, "modl-db-lock-heartbeat");
            thread.setDaemon(true);
            return thread;
        });
    }

    static AdvisoryInstanceLock acquire(DatabaseDialect dialect, DataSource lockConnections, InstanceFence fence,
                                        OperatorNotice notice, LockRelease release, Timing timing,
                                        LockSessionCheck sessionCheck) {
        AdvisoryInstanceLock lock = new AdvisoryInstanceLock(dialect, lockConnections, fence, notice, release, timing, sessionCheck);
        try {
            lock.acquireOrFail();
        } catch (RuntimeException e) {
            lock.heartbeats.shutdownNow();
            throw e;
        }
        long interval = timing.heartbeatInterval().toNanos();
        RepeatingTasks.withFixedDelay(lock.heartbeats, lock::beatSafely, interval, interval, TimeUnit.NANOSECONDS);
        return lock;
    }

    @Override
    public void destroy() {
        if (!destroyed.compareAndSet(false, true)) {
            return;
        }
        if (release.releaseNowOrOnceConnectionsClose(this::releaseSession) == SealOutcome.WAITING) {
            mode.compareAndSet(Mode.SERVING, Mode.RETAINED);
        }
    }

    private void releaseSession() {
        Future<?> released;
        try {
            released = heartbeats.submit(this::endSessionAndReleaseDrivers);
            heartbeats.shutdown();
        } catch (RejectedExecutionException e) {
            log.debug("The database lock heartbeat had already stopped", e);
            release.releaseDrivers();
            return;
        }
        awaitRelease(released);
    }

    private void endSessionAndReleaseDrivers() {
        try {
            endSession();
        } finally {
            release.releaseDrivers();
        }
    }

    private void awaitRelease(Future<?> released) {
        try {
            released.get(timing.releaseWait().toNanos(), TimeUnit.NANOSECONDS);
        } catch (TimeoutException e) {
            log.debug("The database lock is released in the background after a stuck heartbeat", e);
        } catch (ExecutionException e) {
            log.warn("Releasing the database lock failed", e.getCause());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    void heartbeat() {
        try {
            heartbeats.submit(this::beat).get();
        } catch (ExecutionException e) {
            throw new IllegalStateException("The database lock heartbeat failed", e.getCause());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while waiting for the database lock heartbeat", e);
        }
    }

    private void beatSafely() {
        try {
            beat();
        } catch (RuntimeException e) {
            log.warn("The database lock heartbeat failed", e);
        }
    }

    private void beat() {
        switch (mode.get()) {
            case ENDED -> {
            }
            case SERVING, RETAINED -> keepLock();
        }
    }

    private void keepLock() {
        if (session != null && session.owns()) {
            unreachableSinceNanos = 0;
            return;
        }
        if (unreachableSinceNanos == 0) {
            unreachableSinceNanos = System.nanoTime();
        }
        closeSession();
        Attempt attempt = attempt();
        if (attempt instanceof Attempt.Acquired) {
            unreachableSinceNanos = 0;
            log.warn("The database lock connection was lost and the lock was taken again on a fresh connection");
            return;
        }
        if (attempt instanceof Attempt.HeldElsewhere) {
            loseToAnotherServer();
            return;
        }
        if (System.nanoTime() - unreachableSinceNanos < timing.unreachableBudget().toNanos()) {
            return;
        }
        if (attempt instanceof Attempt.Unreachable) {
            stopUnreachable();
        } else {
            loseToAnotherServer();
        }
    }

    private void loseToAnotherServer() {
        stopServing(LOST_NOTICE);
    }

    private void stopUnreachable() {
        stopServing(UNREACHABLE_NOTICE, timing.unreachableBudget().toSeconds());
    }

    private void stopServing(String servingNotice, @Nullable Object... arguments) {
        Mode lostIn = mode.getAndSet(Mode.ENDED);
        closeSession();
        if (lostIn == Mode.RETAINED) {
            notice.publish(RETAINED_LOST_NOTICE);
            heartbeats.shutdown();
        } else if (fence.fence()) {
            notice.publish(servingNotice, arguments);
        }
    }

    private void endSession() {
        mode.set(Mode.ENDED);
        try {
            unlock();
        } finally {
            closeSession();
            heartbeats.shutdown();
        }
    }

    private void acquireOrFail() {
        long deadline = System.nanoTime() + timing.acquireBudget().toNanos();
        boolean holderAnnounced = false;
        boolean outageAnnounced = false;
        for (Attempt last = attempt(); !(last instanceof Attempt.Acquired); last = attempt()) {
            requireAnotherAttempt(last, deadline);
            if (last instanceof Attempt.HeldElsewhere && !holderAnnounced) {
                announceWait(WAITING_FOR_HOLDER_NOTICE, timing.acquireBudget().toSeconds());
                holderAnnounced = true;
            }
            if (last instanceof Attempt.Unreachable unreachable && !outageAnnounced) {
                announceWait(WAITING_FOR_DATABASE_NOTICE, ConnectionCheck.describe(unreachable.failure()),
                    timing.acquireBudget().toSeconds());
                outageAnnounced = true;
            }
            pause(timing.acquireRetry());
        }
    }

    private void announceWait(String message, @Nullable Object... arguments) {
        if (timing.announcesWait()) {
            notice.publish(message, arguments);
        }
    }

    private static void requireAnotherAttempt(Attempt last, long deadline) {
        boolean budgetUsed = System.nanoTime() >= deadline;
        if (last instanceof Attempt.Unreachable unreachable) {
            if (budgetUsed || ConnectionCheck.isSignInRefusal(unreachable.failure())) {
                log.warn("The database could not be reached", unreachable.failure());
                throw new DatabaseUnreachableException(unreachable.failure());
            }
        } else if (budgetUsed) {
            throw new InstanceLockHeldException("Another modl server is using this database. Stop it, or give each "
                + "server its own database.");
        }
    }

    private Attempt attempt() {
        LockSession fresh;
        try {
            fresh = openSession();
        } catch (SQLException e) {
            log.debug("The database lock connection could not be opened", e);
            return new Attempt.Unreachable(e);
        }
        try {
            Attempt attempt = lockOn(fresh);
            if (attempt instanceof Attempt.Acquired) {
                session = fresh;
                ownSession = fresh.self();
            } else {
                fresh.close();
            }
            return attempt;
        } catch (SQLException e) {
            log.debug("The database lock could not be taken", e);
            fresh.close();
            return new Attempt.Unreachable(e);
        }
    }

    private Attempt lockOn(LockSession fresh) throws SQLException {
        if (fresh.tryLock()) {
            return new Attempt.Acquired();
        }
        Optional<LockHolder> holder = fresh.holder();
        if (holder.isEmpty()) {
            return new Attempt.Undecided();
        }
        LockHolder previous = ownSession;
        if (previous == null || !fresh.isSameSession(previous, holder.get())) {
            return new Attempt.HeldElsewhere();
        }
        log.warn("The database lock is still held by this server's previous lock session; ending that session");
        fresh.terminate(holder.get());
        return fresh.tryLock() ? new Attempt.Acquired() : new Attempt.Undecided();
    }

    private LockSession openSession() throws SQLException {
        Connection connection = lockConnections.getConnection();
        try {
            if (!sessionChecked) {
                sessionCheck.inspect(connection);
                sessionChecked = true;
            }
            AdvisoryLockStatements lockStatements = statements == null ? AdvisoryLockStatements.of(dialect, connection) : statements;
            statements = lockStatements;
            lockStatements.prepareSession(connection);
            return new LockSession(connection, lockStatements, lockStatements.self(connection));
        } catch (SQLException | RuntimeException e) {
            LockSession.closeQuietly(connection);
            throw e;
        }
    }

    private void unlock() {
        if (session == null) {
            return;
        }
        try {
            session.unlock();
        } catch (SQLException e) {
            log.warn("Could not release the database lock; it ends with the lock connection", e);
        }
    }

    private void closeSession() {
        LockSession current = session;
        session = null;
        if (current != null) {
            current.close();
        }
    }

    private static void pause(Duration duration) {
        try {
            Thread.sleep(duration);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while waiting for the database lock", e);
        }
    }
}
