package gg.modl.backend.hostedimport.model;

import gg.modl.backend.maintenance.MaintenanceConflict;

public enum ImportBlocker {
    SETUP_COMPLETED,
    ALREADY_IMPORTED,
    HAS_PUNISHMENTS,
    HAS_STAFF,
    HAS_ARTICLES,
    PLUGIN_IMPORT_ACTIVE,
    STORAGE_MOVING,
    DATABASE_MOVING,
    UPDATE_INSTALLING;

    public static ImportBlocker of(MaintenanceConflict conflict) {
        return switch (conflict.running()) {
            case UPDATE -> UPDATE_INSTALLING;
            case DATABASE_MOVE -> DATABASE_MOVING;
            case STORAGE_MOVE -> STORAGE_MOVING;
            case PLUGIN_IMPORT -> PLUGIN_IMPORT_ACTIVE;
            case HOSTED_IMPORT -> throw new IllegalArgumentException("A hosted import never blocks itself");
        };
    }
}
