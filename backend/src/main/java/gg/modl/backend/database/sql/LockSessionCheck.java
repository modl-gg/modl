package gg.modl.backend.database.sql;

import java.sql.Connection;
import java.sql.SQLException;

@FunctionalInterface
interface LockSessionCheck {
    LockSessionCheck NONE = connection -> {
    };

    void inspect(Connection connection) throws SQLException;
}
