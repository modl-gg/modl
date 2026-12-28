package gg.modl.minecraft.core.boot;

import gg.modl.minecraft.core.selfupdate.UpdateSite;
import gg.modl.minecraft.core.util.PluginLogger;

import java.nio.file.Path;
import java.util.Collections;
import java.util.Optional;
import java.util.Set;

public interface PluginHost {
    PlatformType platformType();

    Path dataFolder();

    PluginLogger logger();

    void runOnMainThread(Runnable task);

    Optional<StartupFailure> unmetRequirement();

    Set<Integer> gamePorts();

    UpdateSite updateSite();

    default Set<Integer> rconPorts() {
        return Collections.emptySet();
    }
}
