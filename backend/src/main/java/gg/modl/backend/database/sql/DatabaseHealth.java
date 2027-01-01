package gg.modl.backend.database.sql;

import java.time.Duration;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.LongSupplier;
import javax.sql.DataSource;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.health.contributor.HealthIndicator;
import org.springframework.boot.jdbc.health.DataSourceHealthIndicator;
import org.springframework.stereotype.Component;

@Component("dbHealthContributor")
final class DatabaseHealth implements HealthIndicator {
    static final Duration FRESH_FOR = Duration.ofSeconds(5);

    private final HealthIndicator database;
    private final LongSupplier nanoClock;
    private final ReentrantLock checking = new ReentrantLock();
    private volatile @Nullable Check last;

    @Autowired
    DatabaseHealth(DataSource dataSource) {
        this(dataSource, System::nanoTime);
    }

    DatabaseHealth(DataSource dataSource, LongSupplier nanoClock) {
        this.database = new DataSourceHealthIndicator(dataSource);
        this.nanoClock = nanoClock;
    }

    @Override
    public @Nullable Health health() {
        Check known = last;
        if (known == null) {
            checking.lock();
        } else if (isFresh(known) || !checking.tryLock()) {
            return known.health();
        }
        try {
            Check latest = last;
            if (latest == null || !isFresh(latest)) {
                latest = new Check(database.health(), nanoClock.getAsLong());
                last = latest;
            }
            return latest.health();
        } finally {
            checking.unlock();
        }
    }

    private boolean isFresh(Check check) {
        return nanoClock.getAsLong() - check.at() < FRESH_FOR.toNanos();
    }

    private record Check(@Nullable Health health, long at) {
    }
}
