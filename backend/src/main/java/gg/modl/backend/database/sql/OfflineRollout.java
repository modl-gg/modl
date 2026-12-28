package gg.modl.backend.database.sql;

import static gg.modl.backend.database.jooq.Tables.INSTANCE_STATE;

import gg.modl.backend.database.DatabaseDialect;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.Optional;
import org.jooq.DSLContext;

final class OfflineRollout {
    private OfflineRollout() {
    }

    static Optional<String> end(DatabaseAccess access) {
        DatabaseDialect dialect = access.database().dialect();
        try (Connection connection = access.toolConnections().getConnection()) {
            if (!SchemaCatalog.columnNames(connection, dialect, INSTANCE_STATE.getName()).contains(INSTANCE_STATE.ROLLOUT_VERSION.getName())) {
                return Optional.empty();
            }
            DSLContext dsl = JooqConfiguration.unlistened(connection, dialect);
            Optional<String> version = dsl.select(INSTANCE_STATE.ROLLOUT_VERSION).from(INSTANCE_STATE).where(INSTANCE_STATE.ID.eq(1))
                .fetchOptional(INSTANCE_STATE.ROLLOUT_VERSION);
            if (version.isPresent()) {
                dsl.update(INSTANCE_STATE)
                    .setNull(INSTANCE_STATE.ROLLOUT_VERSION)
                    .setNull(INSTANCE_STATE.ROLLOUT_RELEASE_JSON)
                    .setNull(INSTANCE_STATE.ROLLOUT_STARTED_AT)
                    .set(INSTANCE_STATE.ROLLOUT_RESTARTING, false)
                    .set(INSTANCE_STATE.ROLLOUT_CONTINUED, false)
                    .where(INSTANCE_STATE.ID.eq(1))
                    .execute();
            }
            if (!connection.getAutoCommit()) {
                connection.commit();
            }
            return version;
        } catch (SQLException e) {
            throw DatabaseToolException.failedTo("end the update of the Minecraft servers", e);
        }
    }
}
