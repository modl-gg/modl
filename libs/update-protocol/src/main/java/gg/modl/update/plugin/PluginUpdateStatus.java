package gg.modl.update.plugin;

public enum PluginUpdateStatus {
    CURRENT,
    DOWNLOADING,
    READY,
    RESTART,
    BLOCKED,
    FAILED,
    OTHER;

    public boolean prepared() {
        return this == READY || this == RESTART;
    }

    public boolean needsAttention() {
        return this == BLOCKED || this == FAILED || this == OTHER;
    }
}
