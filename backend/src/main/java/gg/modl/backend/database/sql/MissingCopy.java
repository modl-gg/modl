package gg.modl.backend.database.sql;

public enum MissingCopy {
    NO_MODL_TABLES("its modl tables are missing"),
    NO_MOVE_RECORD("it holds no record of this move"),
    ANOTHER_MOVE("it holds the copy of another move");

    private final String reason;

    MissingCopy(String reason) {
        this.reason = reason;
    }

    public String reason() {
        return reason;
    }
}
