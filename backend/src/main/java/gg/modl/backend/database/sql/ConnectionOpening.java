package gg.modl.backend.database.sql;

import java.sql.Connection;
import java.sql.SQLException;

@FunctionalInterface
interface ConnectionOpening {
    Connection open() throws SQLException;
}
