package gg.modl.backend.infrastructure.scheduling;

public interface BulkWorkPause {
    BulkWorkPause NEVER = () -> false;

    boolean pausesBulkWork();
}
