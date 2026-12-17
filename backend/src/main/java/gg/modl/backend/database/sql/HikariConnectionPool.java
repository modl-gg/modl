package gg.modl.backend.database.sql;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import com.zaxxer.hikari.HikariPoolMXBean;
import com.zaxxer.hikari.metrics.MetricsTrackerFactory;
import java.time.Duration;
import java.util.function.Consumer;
import javax.sql.DataSource;
import org.jspecify.annotations.Nullable;

final class HikariConnectionPool {
    static final Duration CONNECTION_TIMEOUT = Duration.ofSeconds(5);
    static final Duration NO_MAX_LIFETIME = Duration.ZERO;
    static final Consumer<HikariConfig> NO_SETTINGS = config -> {
    };

    private static final Duration OPENING_WAIT = DriverDataSource.DEFAULT_LOGIN_TIMEOUT.plus(CONNECTION_TIMEOUT);

    private final HikariDataSource pool;
    private final PoolConnectionSource connections;

    private HikariConnectionPool(HikariDataSource pool, PoolConnectionSource connections) {
        this.pool = pool;
        this.connections = connections;
    }

    static HikariConnectionPool open(String poolName, DataSource connections, int size, Duration maxLifetime,
                                     @Nullable MetricsTrackerFactory metrics, Consumer<HikariConfig> settings) {
        PoolConnectionSource owned = new PoolConnectionSource(connections, OPENING_WAIT);
        HikariConfig config = new HikariConfig();
        settings.accept(config);
        config.setPoolName(poolName);
        config.setDataSource(owned);
        config.setMaximumPoolSize(size);
        config.setMinimumIdle(Math.min(1, size));
        config.setConnectionTimeout(CONNECTION_TIMEOUT.toMillis());
        config.setMaxLifetime(maxLifetime.toMillis());
        config.setAutoCommit(true);
        config.setMetricsTrackerFactory(metrics);
        try {
            return new HikariConnectionPool(new HikariDataSource(config), owned);
        } catch (RuntimeException e) {
            owned.close();
            throw e;
        }
    }

    DataSource dataSource() {
        return pool;
    }

    boolean closeIfIdle() {
        HikariPoolMXBean bean = pool.isClosed() ? null : pool.getHikariPoolMXBean();
        if (bean != null && bean.getActiveConnections() > 0) {
            return false;
        }
        close();
        return true;
    }

    void close() {
        try {
            pool.close();
        } finally {
            connections.close();
        }
    }
}
