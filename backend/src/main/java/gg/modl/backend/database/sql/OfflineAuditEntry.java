package gg.modl.backend.database.sql;

import static gg.modl.backend.database.jooq.Tables.AUDIT_LOGS;

import gg.modl.backend.database.Sequencer;
import gg.modl.backend.database.StorableText;
import gg.modl.backend.database.TextLimits;
import gg.modl.backend.database.jooq.tables.records.AuditLogsRecord;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.Instant;
import javax.sql.DataSource;
import org.jooq.DSLContext;
import org.jooq.impl.DSL;

final class OfflineAuditEntry {
    private static final String LEVEL = "info";

    private OfflineAuditEntry() {
    }

    static boolean record(DatabaseAccess access, String source, String description, Instant at) {
        if (!access.backupSource().exists()) {
            return false;
        }
        try (Connection connection = writeConnections(access).getConnection()) {
            DSLContext dsl = JooqConfiguration.unlistened(connection, access.database().dialect());
            Long highest = dsl.select(DSL.max(AUDIT_LOGS.ID)).from(AUDIT_LOGS).fetchOne(0, Long.class);
            long id = Math.max(Sequencer.floorAt(at), highest == null ? 0L : highest + 1);
            dsl.insertInto(AUDIT_LOGS)
                .set(new AuditLogsRecord(id, LEVEL, TextLimits.require(AUDIT_LOGS.SOURCE, StorableText.strip(source)),
                    StorableText.strip(description), null, at))
                .execute();
            if (!connection.getAutoCommit()) {
                connection.commit();
            }
            return true;
        } catch (SQLException e) {
            throw DatabaseToolException.failedTo("record the audit entry", e);
        }
    }

    private static DataSource writeConnections(DatabaseAccess access) {
        SqlDatabaseProperties database = access.database();
        if (database.dialect().isExternal()) {
            return access.tracked(ExternalSessions.migration(DriverDataSource.of(database), database.dialect()));
        }
        return access.tracker().track(access.sqliteConnections(access.databaseFile()).migration(), ConnectionRole.MIGRATION);
    }
}
