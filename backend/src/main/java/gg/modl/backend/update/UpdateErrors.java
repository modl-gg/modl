package gg.modl.backend.update;

import gg.modl.backend.maintenance.MaintenanceConflicts;

public final class UpdateErrors {
    public static final String CHECK_DISABLED = "UPDATE_CHECK_DISABLED";
    public static final String VERSION_STALE = "UPDATE_VERSION_STALE";
    public static final String NOT_INSTALLABLE = "UPDATE_NOT_INSTALLABLE";
    public static final String ROLLOUT_NOT_RUNNING = "UPDATE_ROLLOUT_NOT_RUNNING";
    public static final String PANEL_NOT_READY = "UPDATE_PANEL_NOT_READY";
    public static final String IN_PROGRESS = MaintenanceConflicts.UPDATE_IN_PROGRESS;
    public static final String STATE_DAMAGED = "UPDATE_STATE_DAMAGED";
    public static final String STARTING = "UPDATE_STARTING";

    private UpdateErrors() {
    }
}
