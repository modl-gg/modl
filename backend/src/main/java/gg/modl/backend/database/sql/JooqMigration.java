package gg.modl.backend.database.sql;

import gg.modl.backend.database.DatabaseDialect;
import gg.modl.backend.database.unit.UnitFrame;
import java.util.function.Consumer;
import org.flywaydb.core.api.MigrationVersion;
import org.flywaydb.core.api.migration.Context;
import org.flywaydb.core.api.migration.JavaMigration;
import org.jooq.DSLContext;
import org.jspecify.annotations.Nullable;

record JooqMigration(MigrationVersion version, String description, DatabaseDialect dialect, Consumer<DSLContext> work)
    implements JavaMigration {
    @Override
    public MigrationVersion getVersion() {
        return version;
    }

    @Override
    public String getDescription() {
        return description;
    }

    @Override
    public @Nullable Integer getChecksum() {
        return null;
    }

    @Override
    public boolean canExecuteInTransaction() {
        return true;
    }

    @Override
    public void migrate(Context context) {
        UnitFrame.duringMigration(() -> work.accept(JooqConfiguration.unlistened(context.getConnection(), dialect)));
    }
}
