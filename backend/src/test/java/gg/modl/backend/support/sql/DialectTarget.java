package gg.modl.backend.support.sql;

import gg.modl.backend.database.DatabaseDialect;

public record DialectTarget(String name, DatabaseDialect dialect) {
    public boolean isSqlite() {
        return dialect == DatabaseDialect.SQLITE;
    }

    @Override
    public String toString() {
        return name;
    }
}
