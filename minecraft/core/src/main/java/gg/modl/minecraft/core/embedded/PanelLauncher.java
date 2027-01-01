package gg.modl.minecraft.core.embedded;

import gg.modl.minecraft.core.selfupdate.HostedPanel;

import java.util.concurrent.CompletableFuture;

public interface PanelLauncher {
    CompletableFuture<EmbeddedServerHandle> launch(PanelRestarts restarts);

    void recordStall(String reason);

    void shutdown();

    default boolean updating() {
        return false;
    }

    default HostedPanel hostedPanel() {
        return HostedPanel.NONE;
    }
}
