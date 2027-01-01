package gg.modl.backend.database.sql;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.sql.Connection;
import java.sql.SQLException;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;

class ConnectionTrackerTest {
    private static final Duration AWAIT = Duration.ofSeconds(10);

    private final ConnectionTracker tracker = new ConnectionTracker();
    private final AtomicInteger released = new AtomicInteger();

    @Test
    void anOpenAfterTheSealIsRefusedWhileTheLockConnectionsStillOpen() throws SQLException {
        assertEquals(SealOutcome.RELEASED_NOW, tracker.sealThen(released::incrementAndGet));

        assertThrows(SQLException.class, () -> tracker.track(mockConnections(), ConnectionRole.POOL).getConnection());
        tracker.track(mockConnections(), ConnectionRole.LOCK).getConnection().close();

        assertEquals(0, tracker.openConnections());
        assertEquals(1, released.get());
    }

    @Test
    void theReleaseRunsOnceWhenTheLastConnectionCloses() throws SQLException {
        Connection first = tracker.track(mockConnections(), ConnectionRole.POOL).getConnection();
        Connection second = tracker.track(mockConnections(), ConnectionRole.MIGRATION).getConnection();

        assertEquals(SealOutcome.WAITING, tracker.sealThen(released::incrementAndGet));
        first.close();
        assertEquals(0, released.get());

        second.close();
        assertEquals(1, released.get());
        second.close();
        assertEquals(1, released.get());
    }

    @Test
    void anOpenInFlightAtTheSealDelaysTheReleaseUntilItsConnectionCloses() throws Exception {
        CountDownLatch opening = new CountDownLatch(1);
        CountDownLatch answer = new CountDownLatch(1);
        DataSource slow = mock(DataSource.class);
        when(slow.getConnection()).thenAnswer(invocation -> {
            opening.countDown();
            assertTrue(answer.await(AWAIT.toMillis(), TimeUnit.MILLISECONDS));
            return mock(Connection.class);
        });
        DataSource tracked = tracker.track(slow, ConnectionRole.POOL);
        CompletableFuture<Connection> inFlight = CompletableFuture.supplyAsync(() -> openQuietly(tracked));
        assertTrue(opening.await(AWAIT.toMillis(), TimeUnit.MILLISECONDS));

        assertEquals(SealOutcome.WAITING, tracker.sealThen(released::incrementAndGet));
        answer.countDown();
        Connection late = inFlight.get(AWAIT.toMillis(), TimeUnit.MILLISECONDS);
        assertEquals(0, released.get());

        late.close();
        assertEquals(1, released.get());
    }

    @Test
    void aSealThatLosesTheRaceToTheLastCloseReportsTheLockAsAlreadyReleased() {
        assertEquals(SealOutcome.RELEASED_NOW, tracker.sealThen(released::incrementAndGet));

        assertEquals(SealOutcome.ALREADY_RELEASED, tracker.sealThen(released::incrementAndGet));
        assertEquals(1, released.get());
    }

    @Test
    void anOpenThatRunsOutOfMemoryIsNotCounted() throws SQLException {
        DataSource failing = mock(DataSource.class);
        when(failing.getConnection()).thenThrow(new OutOfMemoryError("Java heap space"));

        assertThrows(OutOfMemoryError.class, () -> tracker.track(failing, ConnectionRole.POOL).getConnection());

        assertEquals(0, tracker.openConnections());
        assertEquals(SealOutcome.RELEASED_NOW, tracker.sealThen(released::incrementAndGet));
    }

    @Test
    void aFailedOpenIsNotCounted() throws SQLException {
        DataSource failing = mock(DataSource.class);
        when(failing.getConnection()).thenThrow(new SQLException("refused"));

        assertThrows(SQLException.class, () -> tracker.track(failing, ConnectionRole.POOL).getConnection());

        assertEquals(0, tracker.openConnections());
        assertEquals(SealOutcome.RELEASED_NOW, tracker.sealThen(released::incrementAndGet));
    }

    private static DataSource mockConnections() throws SQLException {
        DataSource dataSource = mock(DataSource.class);
        when(dataSource.getConnection()).thenAnswer(invocation -> mock(Connection.class));
        return dataSource;
    }

    private static Connection openQuietly(DataSource connections) {
        try {
            return connections.getConnection();
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }
}
