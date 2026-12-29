package gg.modl.backend.database.sql;

import static gg.modl.backend.database.jooq.Tables.AUDIT_LOGS;

import gg.modl.backend.database.Sequencer;
import gg.modl.backend.database.jooq.tables.records.AuditLogsRecord;
import gg.modl.backend.database.text.StorableText;
import gg.modl.backend.database.text.TextLimits;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.Instant;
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
        try (Connection connection = access.toolConnections().getConnection()) {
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
}
