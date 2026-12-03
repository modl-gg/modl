package gg.modl.backend.database.selection;

@FunctionalInterface
public interface StartupHeartbeat {
    StartupHeartbeat NONE = () -> { };

    void beat();
}
