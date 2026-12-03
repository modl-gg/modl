package gg.modl.backend.database.sql;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

public final class DatabaseNameCase {
    static final String NAMES_QUERY = "SELECT DATABASE(), @@lower_case_table_names";
    private static final int EXACT_NAMES = 0;

    private DatabaseNameCase() {
    }

    public static boolean serverIgnoresCase(SqlDatabaseProperties database) {
        if (!database.dialect().isMysqlFamily()) {
            return false;
        }
        try (Connection connection = ConnectionCheck.connect(database);
             Statement statement = connection.createStatement();
             ResultSet result = statement.executeQuery(NAMES_QUERY)) {
            return result.next() && ignoresCase(result.getInt(2));
        } catch (ConnectFailedException | SQLException e) {
            return false;
        }
    }

    static boolean ignoresCase(int lowerCaseTableNames) {
        return lowerCaseTableNames != EXACT_NAMES;
    }
}
