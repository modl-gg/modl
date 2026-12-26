package gg.modl.backend.database.sql;

import gg.modl.backend.infrastructure.startup.StartRefusedException;
import java.sql.SQLException;

final class DatabaseUnreachableException extends StartRefusedException {
    private final SQLException failure;

    DatabaseUnreachableException(SQLException failure) {
        super("modl could not reach its database (" + ConnectionCheck.describe(failure) + "). Check that it runs, and check"
            + " MODL_DATABASE_URL and its user name and password (embedded.database).", failure);
        this.failure = failure;
    }

    SQLException failure() {
        return failure;
    }
}
