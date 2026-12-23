package gg.modl.minecraft.modded.adapter;

import gg.modl.minecraft.core.boot.PlatformType;
import gg.modl.minecraft.core.boot.RuntimeLibraryLoader;
import gg.modl.minecraft.core.connection.DetectedForwarding;
import gg.modl.minecraft.core.util.PluginLogger;
import org.jspecify.annotations.Nullable;

import java.nio.file.Path;

public interface ModdedLoader {
    PlatformType platformType();

    String displayName();

    String serverVersion();

    String minecraftVersion();

    Path serverDirectory();

    Path configDirectory();

    boolean isLoaded(String modId);

    @Nullable String modVersion(String modId);

    boolean hasPacketEvents();

    DetectedForwarding forwarding();

    RuntimeLibraryLoader loadLibraries(PluginLogger logger, Path dataFolder);

    void onServerStopping(Runnable task);

    void listen(ServerEvents events);
}
