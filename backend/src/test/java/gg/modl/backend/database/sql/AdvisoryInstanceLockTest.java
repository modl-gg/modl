package gg.modl.backend.database.sql;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;

import gg.modl.backend.database.DatabaseDialect;
import gg.modl.backend.infrastructure.logging.OperatorNotice;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;

class AdvisoryInstanceLockTest {
    private static final long FIRST_SESSION = 1;
    private static final Duration DESTROY_BOUND = Duration.ofMillis(500);
    private static final Duration RELEASE_TIMEOUT = Duration.ofSeconds(5);
    private static final Duration RELEASE_WAIT = Duration.ofMillis(100);
    private static final AdvisoryInstanceLock.Timing TIMING = new AdvisoryInstanceLock.Timing(Duration.ofSeconds(2),
        Duration.ofMillis(50), Duration.ofSeconds(30), Duration.ofHours(1), true, RELEASE_WAIT);
    private static final AdvisoryInstanceLock.Timing PATIENT_TIMING = new AdvisoryInstanceLock.Timing(Duration.ofSeconds(2),
        Duration.ofMillis(50), Duration.ofSeconds(30), Duration.ofHours(1), true, RELEASE_TIMEOUT);
    private static final Duration SHORT_BUDGET = Duration.ofMillis(200);
    private static final String REFUSED = "Connection refused";
    private static final String UNLOCKED_FIRST = "drivers released after the unlock";
    private static final String STILL_LOCKED = "drivers released while the lock was held";

    private final FakeLockServer server = new FakeLockServer();
    private final InstanceFence fence = new InstanceFence();
    private final OperatorNotice notice = mock(OperatorNotice.class);
    private final ConnectionTracker tracker = new ConnectionTracker();

    @Test
    void aHeartbeatOnTheLiveOwnSessionKeepsServing() {
        AdvisoryInstanceLock lock = acquire();

        lock.heartbeat();

        assertEquals(InstanceFence.State.SERVING, fence.state());
        assertEquals(FIRST_SESSION, server.holder());
        verify(notice, never()).publish(anyString());
        lock.destroy();
    }

    @Test
    void aNetworkBlipWhileTheServerKeepsTheOldSessionEndsItAndTakesTheLockAgain() {
        AdvisoryInstanceLock lock = acquire();
        server.breakClientOf(FIRST_SESSION);

        lock.heartbeat();

        assertEquals(InstanceFence.State.SERVING, fence.state());
        assertTrue(server.holder() != null && server.holder() != FIRST_SESSION, String.valueOf(server.holder()));
        verify(notice, never()).publish(anyString());
        lock.destroy();
    }

    @Test
    void aLockTakenByAnotherSessionFencesTheInstanceWithOneNotice() {
        AdvisoryInstanceLock lock = acquire();
        server.breakClientOf(FIRST_SESSION);
        server.takeLockFor(FakeLockServer.OTHER_SESSION);

        lock.heartbeat();
        lock.heartbeat();

        assertEquals(InstanceFence.State.FENCED, fence.state());
        verify(notice).publish(AdvisoryInstanceLock.LOST_NOTICE);
        lock.destroy();
    }

    @Test
    void aReusedSessionIdAfterADatabaseRestartIsAnotherInstanceAndIsNeverEnded() {
        AdvisoryInstanceLock lock = acquire();
        server.restartWithLockTakenBy(FIRST_SESSION);

        lock.heartbeat();
        lock.heartbeat();

        assertEquals(InstanceFence.State.FENCED, fence.state());
        assertEquals(FIRST_SESSION, server.holder());
        verify(notice).publish(AdvisoryInstanceLock.LOST_NOTICE);
        lock.destroy();
    }

    @Test
    void aServerThatHidesItsUptimeStillTakesTheLockAndEndsItsOwnStaleSession() {
        server.hideUptime();
        AdvisoryInstanceLock lock = acquire();
        server.breakClientOf(FIRST_SESSION);

        lock.heartbeat();

        assertEquals(InstanceFence.State.SERVING, fence.state());
        assertTrue(server.holder() != null && server.holder() != FIRST_SESSION, String.valueOf(server.holder()));
        verify(notice, never()).publish(anyString());
        lock.destroy();
    }

    @Test
    void destroyReturnsWhileAHeartbeatIsStuckAndTheLockIsReleasedAfterIt() throws Exception {
        CountDownLatch driversReleased = new CountDownLatch(1);
        AdvisoryInstanceLock lock = acquire(new LockRelease(tracker, driversReleased::countDown), TIMING);
        FakeLockServer.BlockedCheck blocked = server.blockOwnershipChecksOf(FIRST_SESSION);
        CompletableFuture<Void> stuckBeat = CompletableFuture.runAsync(lock::heartbeat);
        blocked.entered().await();

        long started = System.nanoTime();
        lock.destroy();
        Duration destroy = Duration.ofNanos(System.nanoTime() - started);

        assertTrue(destroy.compareTo(DESTROY_BOUND) < 0, destroy.toString());
        assertTrue(destroy.compareTo(RELEASE_WAIT) >= 0, destroy.toString());
        assertEquals(FIRST_SESSION, server.holder());
        assertEquals(1, driversReleased.getCount());
        blocked.release().countDown();
        stuckBeat.join();
        awaitReleased();
        assertTrue(driversReleased.await(RELEASE_TIMEOUT.toMillis(), TimeUnit.MILLISECONDS));
    }

    @Test
    void destroyEndsTheLockSessionBeforeReleasingTheDriversAndWaitsForBoth() {
        List<String> events = new CopyOnWriteArrayList<>();
        AdvisoryInstanceLock lock = acquire(new LockRelease(tracker,
            () -> events.add(server.holder() == null ? UNLOCKED_FIRST : STILL_LOCKED)), PATIENT_TIMING);

        lock.destroy();

        assertEquals(List.of(UNLOCKED_FIRST), events);
        assertNull(server.holder());
    }

    @Test
    void aRetainedLockKeepsBeatingAndIsReleasedOnceTheLastConnectionCloses() throws Exception {
        AdvisoryInstanceLock lock = acquire();
        Connection open = tracker.track(server.connections(), ConnectionRole.POOL).getConnection();
        lock.destroy();

        lock.heartbeat();
        assertEquals(FIRST_SESSION, server.holder());

        open.close();
        awaitReleased();
        verify(notice, never()).publish(anyString());
    }

    @Test
    void aRetainedLockThatIsLostPublishesTheRetainedNotice() throws SQLException {
        AdvisoryInstanceLock lock = acquire();
        Connection open = tracker.track(server.connections(), ConnectionRole.POOL).getConnection();
        lock.destroy();
        server.breakClientOf(FIRST_SESSION);
        server.takeLockFor(FakeLockServer.OTHER_SESSION);

        lock.heartbeat();

        verify(notice).publish(AdvisoryInstanceLock.RETAINED_LOST_NOTICE);
        verify(notice, never()).publish(AdvisoryInstanceLock.LOST_NOTICE);
        open.close();
    }

    @Test
    void aDatabaseThatNeverAnswersRefusesTheStartWithoutNamingAnotherServer() {
        server.refuseConnections(REFUSED, null, Integer.MAX_VALUE);

        DatabaseUnreachableException refused = assertThrows(DatabaseUnreachableException.class, () -> acquireWithin(SHORT_BUDGET));

        assertTrue(refused.getMessage().startsWith("modl could not reach its database (" + REFUSED + ")."), refused.getMessage());
        assertInstanceOf(SQLException.class, refused.getCause());
        assertTrue(server.refusedConnections() > 1, String.valueOf(server.refusedConnections()));
        verify(notice).publish(AdvisoryInstanceLock.WAITING_FOR_DATABASE_NOTICE, REFUSED, SHORT_BUDGET.toSeconds());
        verifyNoMoreInteractions(notice);
    }

    @Test
    void aRefusedSignInFailsOnTheFirstAttempt() {
        server.refuseConnections("Access denied for user 'modl'", "28000", Integer.MAX_VALUE);

        assertThrows(DatabaseUnreachableException.class, this::acquire);

        assertEquals(1, server.refusedConnections());
        verifyNoInteractions(notice);
    }

    @Test
    void aDatabaseThatStartsLateIsWaitedFor() {
        server.refuseConnections(REFUSED, "08001", 2);

        AdvisoryInstanceLock lock = acquire();

        assertEquals(2, server.refusedConnections());
        assertEquals(FIRST_SESSION, server.holder());
        verify(notice).publish(AdvisoryInstanceLock.WAITING_FOR_DATABASE_NOTICE, REFUSED, TIMING.acquireBudget().toSeconds());
        verifyNoMoreInteractions(notice);
        lock.destroy();
    }

    @Test
    void aLockHeldByAnotherServerIsNamedWhileWaitingAndInTheRefusal() {
        server.takeLockFor(FakeLockServer.OTHER_SESSION);

        InstanceLockHeldException held = assertThrows(InstanceLockHeldException.class, () -> acquireWithin(SHORT_BUDGET));

        assertTrue(held.getMessage().startsWith("Another modl server is using this database. "), held.getMessage());
        verify(notice).publish(AdvisoryInstanceLock.WAITING_FOR_HOLDER_NOTICE, SHORT_BUDGET.toSeconds());
        verifyNoMoreInteractions(notice);
    }

    @Test
    void anOutageWithinTheBudgetKeepsServingAndTheLockIsTakenAgain() {
        AdvisoryInstanceLock lock = acquire();
        server.breakClientOf(FIRST_SESSION);
        server.refuseConnections(REFUSED, null, 1);

        lock.heartbeat();
        assertEquals(InstanceFence.State.SERVING, fence.state());

        lock.heartbeat();
        assertEquals(InstanceFence.State.SERVING, fence.state());
        assertTrue(server.holder() != null && server.holder() != FIRST_SESSION, String.valueOf(server.holder()));
        verify(notice, never()).publish(anyString());
        lock.destroy();
    }

    @Test
    void anOutageLongerThanTheBudgetFencesAndNamesTheDatabase() {
        AdvisoryInstanceLock lock = acquire(standardRelease(), new AdvisoryInstanceLock.Timing(Duration.ofSeconds(2),
            Duration.ofMillis(50), Duration.ZERO, Duration.ofHours(1), true, RELEASE_WAIT), LockSessionCheck.NONE);
        server.breakClientOf(FIRST_SESSION);
        server.refuseConnections(REFUSED, null, Integer.MAX_VALUE);

        lock.heartbeat();
        lock.heartbeat();

        assertEquals(InstanceFence.State.FENCED, fence.state());
        verify(notice).publish(AdvisoryInstanceLock.UNREACHABLE_NOTICE, 0L);
        verifyNoMoreInteractions(notice);
        lock.destroy();
    }

    @Test
    void anOutageFencesBeforeTheDatabaseCanGiveTheLockToAnotherServer() {
        Duration unseen = AdvisoryInstanceLock.Timing.UNSEEN_LOSS;

        assertEquals(Duration.ofSeconds(40), unseen);
        assertTrue(AdvisoryInstanceLock.Timing.DEFAULT.unreachableBudget().plus(unseen)
            .compareTo(AdvisoryLockStatements.SESSION_TIMEOUT) <= 0);
        assertTrue(AdvisoryInstanceLock.Timing.DEFAULT.unreachableBudget().compareTo(Duration.ofMinutes(1)) > 0);
    }

    @Test
    void theWrongKindOfDatabaseRefusesTheStartAndClosesItsConnection() {
        server.identifyAs("MySQL", "5.5.5-10.11.8-MariaDB", 10, 11);

        DatabaseUnsupportedException refused = assertThrows(DatabaseUnsupportedException.class, this::acquireForAStart);

        assertEquals("This is a MariaDB server; choose MariaDB. Change the address in MODL_DATABASE_URL (embedded.database.url).",
            refused.getMessage());
        assertEquals(1, server.openedConnections());
        assertNull(server.holder());
        verifyNoInteractions(notice);
    }

    @Test
    void anOlderDatabaseStartsWithOneNotice() {
        server.identifyAs("MySQL", "8.0.36", 8, 0);
        AdvisoryInstanceLock lock = acquireForAStart();
        server.breakClientOf(FIRST_SESSION);

        lock.heartbeat();

        assertEquals(InstanceFence.State.SERVING, fence.state());
        verify(notice).publish(StartVersionCheck.OLDER_NOTICE, "MySQL 8.0 is older than 8.4");
        verifyNoMoreInteractions(notice);
        lock.destroy();
    }

    @Test
    void aSupportedDatabaseStartsWithoutANotice() {
        acquireForAStart().destroy();

        verifyNoInteractions(notice);
    }

    private AdvisoryInstanceLock acquireForAStart() {
        return acquire(standardRelease(), TIMING, new StartVersionCheck(DatabaseDialect.MYSQL, notice));
    }

    private AdvisoryInstanceLock acquireWithin(Duration budget) {
        return acquire(standardRelease(), new AdvisoryInstanceLock.Timing(budget, Duration.ofMillis(20), Duration.ofSeconds(30),
            Duration.ofHours(1), true, RELEASE_WAIT), LockSessionCheck.NONE);
    }

    private LockRelease standardRelease() {
        return new LockRelease(tracker, ClassLoader.getPlatformClassLoader());
    }

    private AdvisoryInstanceLock acquire() {
        return acquire(standardRelease(), TIMING);
    }

    private AdvisoryInstanceLock acquire(LockRelease release, AdvisoryInstanceLock.Timing timing) {
        return acquire(release, timing, LockSessionCheck.NONE);
    }

    private AdvisoryInstanceLock acquire(LockRelease release, AdvisoryInstanceLock.Timing timing, LockSessionCheck sessionCheck) {
        DataSource connections = server.connections();
        return AdvisoryInstanceLock.acquire(DatabaseDialect.MYSQL, connections, fence, notice, release, timing, sessionCheck);
    }

    private void awaitReleased() throws InterruptedException {
        long deadline = System.nanoTime() + RELEASE_TIMEOUT.toNanos();
        while (server.holder() != null) {
            if (System.nanoTime() >= deadline) {
                throw new IllegalStateException("The lock was not released within " + RELEASE_TIMEOUT);
            }
            Thread.sleep(10);
        }
    }
}
