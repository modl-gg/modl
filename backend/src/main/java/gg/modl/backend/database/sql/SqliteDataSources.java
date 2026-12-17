package gg.modl.backend.database.sql;

import com.zaxxer.hikari.metrics.MetricsTrackerFactory;
import org.jspecify.annotations.Nullable;
import javax.sql.DataSource;

final class SqliteDataSources implements ConnectionPools {
    static final int WRITER_POOL_SIZE = 1;
    static final int READER_POOL_SIZE = 3;

    private final HikariConnectionPool writer;
    private final HikariConnectionPool reader;

    private SqliteDataSources(HikariConnectionPool writer, HikariConnectionPool reader) {
        this.writer = writer;
        this.reader = reader;
    }

    static SqliteDataSources open(SqliteConnections connections, ConnectionTracker tracker, @Nullable MetricsTrackerFactory metrics) {
        HikariConnectionPool writer = HikariConnectionPool.open("modl-sqlite-writer",
            tracker.track(connections.writer(), ConnectionRole.POOL), WRITER_POOL_SIZE, HikariConnectionPool.NO_MAX_LIFETIME,
            metrics, HikariConnectionPool.NO_SETTINGS);
        try {
            return new SqliteDataSources(writer, HikariConnectionPool.open("modl-sqlite-reader",
                tracker.track(connections.reader(), ConnectionRole.POOL), READER_POOL_SIZE, HikariConnectionPool.NO_MAX_LIFETIME,
                metrics, config -> config.setConnectionInitSql(SqliteConnections.QUERY_ONLY)));
        } catch (RuntimeException e) {
            writer.close();
            throw e;
        }
    }

    @Override
    public DataSource writer() {
        return writer.dataSource();
    }

    @Override
    public DataSource reader() {
        return reader.dataSource();
    }

    @Override
    public boolean closeIfIdle() {
        boolean readerClosed = reader.closeIfIdle();
        boolean writerClosed = writer.closeIfIdle();
        return readerClosed && writerClosed;
    }
}
