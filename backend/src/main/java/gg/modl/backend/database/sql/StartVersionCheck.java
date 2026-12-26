package gg.modl.backend.database.sql;

import gg.modl.backend.database.DatabaseDialect;
import gg.modl.backend.infrastructure.logging.OperatorNotice;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.Optional;

record StartVersionCheck(DatabaseDialect dialect, OperatorNotice notice) implements LockSessionCheck {
    static final String OLDER_NOTICE = "{}, which modl is tested with; upgrade the database server.";

    @Override
    public void inspect(Connection connection) throws SQLException {
        Optional<ServerVersionCheck.Problem> found = ServerVersionCheck.problem(dialect, connection.getMetaData());
        if (found.isEmpty()) {
            return;
        }
        ServerVersionCheck.Problem problem = found.get();
        switch (problem.kind()) {
            case WRONG_KIND -> throw new DatabaseUnsupportedException(problem);
            case OLDER -> notice.publish(OLDER_NOTICE, problem.text());
        }
    }
}
