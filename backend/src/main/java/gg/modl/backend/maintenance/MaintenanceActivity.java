package gg.modl.backend.maintenance;

public interface MaintenanceActivity {
    MaintenanceKind kind();

    boolean isActive();
}
