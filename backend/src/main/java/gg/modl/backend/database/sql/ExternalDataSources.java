package gg.modl.backend.database.sql;

import com.zaxxer.hikari.metrics.MetricsTrackerFactory;
import gg.modl.backend.database.DatabaseDialect;
import org.jspecify.annotations.Nullable;
import java.time.Duration;
import java.util.Locale;
import javax.sql.DataSource;

final class ExternalDataSources implements ConnectionPools {
    static final Duration MAX_LIFETIME = Duration.ofMinutes(30);

    private static final String READ_COMMITTED = "TRANSACTION_READ_COMMITTED";

    private final HikariConnectionPool pool;

    private ExternalDataSources(HikariConnectionPool pool) {
        this.pool = pool;
    }

    static ExternalDataSources open(DataSource connections, DatabaseDialect dialect, int poolSize, ConnectionTracker tracker,
                                    @Nullable MetricsTrackerFactory metrics) {
        return new ExternalDataSources(HikariConnectionPool.open("modl-" + dialect.name().toLowerCase(Locale.ROOT),
            tracker.track(connections, ConnectionRole.POOL), poolSize, MAX_LIFETIME, metrics,
            config -> config.setTransactionIsolation(READ_COMMITTED)));
    }

    @Override
    public DataSource writer() {
        return pool.dataSource();
    }

    @Override
    public DataSource reader() {
        return pool.dataSource();
    }

    @Override
    public boolean closeIfIdle() {
        return pool.closeIfIdle();
    }
}
