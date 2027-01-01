package gg.modl.backend.database.sql;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.IntStream;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.health.contributor.HealthIndicator;
import org.springframework.boot.health.contributor.Status;
import org.springframework.boot.jdbc.autoconfigure.health.DataSourceHealthContributorAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.jdbc.datasource.AbstractDataSource;

@Timeout(20)
class DatabaseHealthTest {
    private static final int CALLS = 200;
    private static final int BORROWED_PER_CHECK = 2;

    private final AtomicLong nanos = new AtomicLong();
    private final CountedDatabase database = new CountedDatabase();

    @Test
    void manyHealthRequestsAskTheDatabaseOnce() {
        runner().run(context -> {
            HealthIndicator health = context.getBean("dbHealthContributor", HealthIndicator.class);

            assertThat(atOnce(() -> health.health().getStatus())).containsOnly(Status.UP);
            assertThat(database.borrowed).hasValue(BORROWED_PER_CHECK);
        });
    }

    @Test
    void aLostDatabaseIsNoticedAfterAFewSeconds() {
        HealthIndicator health = new DatabaseHealth(database, nanos::get);
        assertThat(statusOf(health)).isEqualTo(Status.UP);
        database.lost = true;
        assertThat(statusOf(health)).isEqualTo(Status.UP);
        nanos.addAndGet(DatabaseHealth.FRESH_FOR.toNanos());

        assertThat(statusOf(health)).isEqualTo(Status.DOWN);
    }

    @Test
    void aSlowDatabaseHoldsOneCallerOnly() throws Exception {
        HealthIndicator health = new DatabaseHealth(database, nanos::get);
        health.health();
        nanos.addAndGet(DatabaseHealth.FRESH_FOR.toNanos());
        CountDownLatch slow = new CountDownLatch(1);
        database.slow = slow;
        try (ExecutorService callers = Executors.newVirtualThreadPerTaskExecutor()) {
            Future<Status> waiting = callers.submit(() -> statusOf(health));
            database.asked.await();
            try {
                assertThat(statusOf(health)).isEqualTo(Status.UP);
                assertThat(waiting.isDone()).isFalse();
            } finally {
                slow.countDown();
            }
            assertThat(waiting.get()).isEqualTo(Status.UP);
        }
        assertThat(database.borrowed).hasValue(2 * BORROWED_PER_CHECK);
    }

    private static Status statusOf(HealthIndicator health) {
        return Objects.requireNonNull(health.health()).getStatus();
    }

    private ApplicationContextRunner runner() {
        return new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(DataSourceHealthContributorAutoConfiguration.class))
            .withBean(DataSource.class, () -> database)
            .withUserConfiguration(DatabaseHealth.class);
    }

    private static List<Status> atOnce(Callable<Status> call) throws Exception {
        try (ExecutorService callers = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Status> answers = new ArrayList<>();
            for (Future<Status> answer : callers.invokeAll(IntStream.range(0, CALLS).mapToObj(index -> call).toList())) {
                answers.add(answer.get());
            }
            return answers;
        }
    }

    private static final class CountedDatabase extends AbstractDataSource {
        private final AtomicInteger borrowed = new AtomicInteger();
        private final CountDownLatch asked = new CountDownLatch(BORROWED_PER_CHECK + 1);
        private volatile CountDownLatch slow = new CountDownLatch(0);
        private volatile boolean lost;

        @Override
        public Connection getConnection() throws SQLException {
            borrowed.incrementAndGet();
            asked.countDown();
            try {
                slow.await();
            } catch (InterruptedException stopped) {
                throw new SQLException(stopped);
            }
            if (lost) {
                throw new SQLException("gone");
            }
            Connection connection = mock(Connection.class);
            DatabaseMetaData metaData = mock(DatabaseMetaData.class);
            when(connection.getMetaData()).thenReturn(metaData);
            when(metaData.getDatabaseProductName()).thenReturn("test");
            when(connection.isValid(anyInt())).thenReturn(true);
            return connection;
        }

        @Override
        public Connection getConnection(String username, String password) throws SQLException {
            return getConnection();
        }
    }
}
