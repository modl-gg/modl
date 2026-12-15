package gg.modl.minecraft.core.embedded;

@FunctionalInterface
public interface PanelRestarts {
    void request(PanelRestartReason reason);
}
