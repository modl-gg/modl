package gg.modl.backend.maintenance;

public enum MaintenanceKind {
    UPDATE,
    DATABASE_MOVE,
    STORAGE_MOVE,
    PLUGIN_IMPORT,
    HOSTED_IMPORT;

    boolean pausesBulkWork() {
        return this == UPDATE || this == DATABASE_MOVE;
    }
}
