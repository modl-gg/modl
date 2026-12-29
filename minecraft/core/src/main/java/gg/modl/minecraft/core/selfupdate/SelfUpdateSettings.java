package gg.modl.minecraft.core.selfupdate;

import gg.modl.minecraft.core.PluginConfiguration;
import gg.modl.minecraft.core.connection.config.ConnectionConfig;
import gg.modl.minecraft.core.embedded.ForwardedSwitches;
import gg.modl.minecraft.core.embedded.ReleaseSource;
import gg.modl.minecraft.core.util.PluginLogger;

import java.nio.file.Path;
import java.util.Map;

final class SelfUpdateSettings {
    private final boolean installs;
    private final Map<String, String> switches;

    SelfUpdateSettings(boolean installs, Map<String, String> switches) {
        this.installs = installs;
        this.switches = switches;
    }

    static SelfUpdateSettings read(ConnectionConfig config, Path dataFolder, PluginLogger logger) {
        Map<String, String> switches = ForwardedSwitches.forwarded(PluginConfiguration.updateChecksEnabled(dataFolder, logger),
                config.getEmbedded().getDownloadUrl());
        return new SelfUpdateSettings(ForwardedSwitches.updateChecks(switches)
                && PluginConfiguration.installsUpdates(dataFolder, logger), switches);
    }

    boolean installs() {
        return installs;
    }

    ReleaseSource source() {
        return ReleaseSource.of(switches);
    }
}
