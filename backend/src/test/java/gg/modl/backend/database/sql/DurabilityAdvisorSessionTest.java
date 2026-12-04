package gg.modl.backend.database.sql;

import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.database.DatabaseDialect;
import gg.modl.backend.infrastructure.logging.OperatorNotice;
import gg.modl.backend.support.sql.DialectTarget;
import gg.modl.backend.support.sql.ExternalDialectTest;
import gg.modl.backend.support.sql.TestDialects;
import java.sql.Connection;
import java.util.List;
import org.jooq.impl.DSL;

class DurabilityAdvisorSessionTest {
    private static final String SYNCHRONOUS_COMMIT = "synchronous_commit";

    @ExternalDialectTest
    void modlSessionsAreStrictAndCommitSynchronouslyWhateverTheDatabaseDefaults(DialectTarget target) throws Exception {
        SqlDatabaseProperties database = TestDialects.freshDatabase(target);
        if (target.dialect() == DatabaseDialect.POSTGRESQL) {
            TestDialects.execute(target, "ALTER DATABASE " + TestDialects.databaseName(database) + " SET "
                + SYNCHRONOUS_COMMIT + " = off");
        }

        List<DurabilityWarning> warnings;
        try (Connection connection = ConnectionCheck.connect(database)) {
            warnings = new DurabilityAdvisor(target.dialect(), DSL.using(connection, target.dialect().sqlDialect()),
                new OperatorNotice()).warnings();
        }

        assertThat(warnings)
            .noneMatch(warning -> warning.kind() == DurabilityWarning.Kind.NOT_STRICT)
            .noneMatch(warning -> SYNCHRONOUS_COMMIT.equals(warning.setting()));
    }
}
