package gg.modl.backend.database.sql;

import gg.modl.backend.infrastructure.startup.StartRefusedException;

final class DatabaseUnsupportedException extends StartRefusedException {
    DatabaseUnsupportedException(ServerVersionCheck.Problem problem) {
        super(problem.text() + ". Change the address in MODL_DATABASE_URL (embedded.database.url).");
    }
}
