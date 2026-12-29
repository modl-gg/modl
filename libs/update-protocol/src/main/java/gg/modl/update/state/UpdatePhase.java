package gg.modl.update.state;

public enum UpdatePhase {
    STAGED,
    BACKING_UP,
    MIGRATING,
    STARTING,
    UNKNOWN;

    public boolean beforeMigration() {
        return this == STAGED || this == BACKING_UP;
    }

    public boolean mayHaveChangedDatabase() {
        return !beforeMigration();
    }
}
