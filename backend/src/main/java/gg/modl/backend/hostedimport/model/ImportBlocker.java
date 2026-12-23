package gg.modl.backend.hostedimport.model;

import gg.modl.backend.maintenance.MaintenanceConflict;
import gg.modl.backend.maintenance.MaintenanceKind;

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
        if (conflict.starting() != MaintenanceKind.HOSTED_IMPORT) {
            throw new IllegalArgumentException("Only a conflict of a hosted import names an import blocker");
        }
        return valueOf(conflict.code());
    }
}
