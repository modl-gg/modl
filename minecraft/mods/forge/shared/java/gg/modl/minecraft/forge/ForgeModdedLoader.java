package gg.modl.minecraft.forge;

import gg.modl.minecraft.core.boot.PlatformType;
import gg.modl.minecraft.core.boot.RuntimeLibraryLoader;
import gg.modl.minecraft.core.connection.DetectedForwarding;
import gg.modl.minecraft.core.connection.ProxyForwarding;
import gg.modl.minecraft.core.plugin.PluginInfo;
import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.minecraft.forge.features.ForgeWorldGuards;
import gg.modl.minecraft.modded.ModdedRuntimeLibraries;
import gg.modl.minecraft.modded.adapter.ModdedLoader;
import gg.modl.minecraft.modded.adapter.ServerEvents;
import gg.modl.update.release.ArtifactKind;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.fml.ModContainer;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.loading.FMLPaths;

import java.nio.file.Path;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

final class ForgeModdedLoader implements ModdedLoader {
    private static final String DISPLAY_NAME = "Forge";

    @Override
    public PlatformType platformType() {
        return PlatformType.FORGE;
    }

    @Override
    public ArtifactKind artifact() {
        return ArtifactKind.FORGE;
    }

    @Override
    public String loaderModId() {
        return ForgeModIds.LOADER;
    }

    @Override
    public Optional<Path> modJar() {
        return Optional.ofNullable(ModList.get().getModFileById(PluginInfo.ID)).map(modl -> modl.getFile().getFilePath());
    }

    @Override
    public String displayName() {
        return DISPLAY_NAME;
    }

    @Override
    public String serverVersion() {
        return DISPLAY_NAME + " " + versionOf(ForgeModIds.LOADER) + " (MC: " + minecraftVersion() + ")";
    }

    @Override
    public String minecraftVersion() {
        return versionOf(ForgeModIds.MINECRAFT);
    }

    @Override
    public Path serverDirectory() {
        return FMLPaths.GAMEDIR.get();
    }

    @Override
    public Path configDirectory() {
        return FMLPaths.CONFIGDIR.get();
    }

    @Override
    public boolean isLoaded(String modId) {
        return ModList.get().isLoaded(modId);
    }

    @Override
    public @Nullable String modVersion(String modId) {
        return ModList.get().getModContainerById(modId).map(ModContainer::getModInfo).map(info -> info.getVersion().toString())
                .orElse(null);
    }

    @Override
    public boolean hasPacketEvents() {
        return false;
    }

    @Override
    public DetectedForwarding forwarding() {
        if (isLoaded(ForgeModIds.PROXY_COMPATIBLE_FORGE)) {
            return DetectedForwarding.byMod(ProxyForwarding.PROXY_COMPATIBLE_FORGE, ForgeModIds.PROXY_COMPATIBLE_FORGE_NAME);
        }
        return DetectedForwarding.none();
    }

    @Override
    public RuntimeLibraryLoader loadLibraries(PluginLogger logger, Path dataFolder) {
        return ModdedRuntimeLibraries.bundled(PlatformType.FORGE, logger, dataFolder, ForgeModdedLoader.class.getClassLoader());
    }

    @Override
    public void onServerStopping(Runnable task) {
        ForgeEvents.on(ServerStoppingEvent.class, stopping -> task.run());
    }

    @Override
    public void listen(ServerEvents events) {
        ForgeEvents.on(ServerStartedEvent.class, started -> events.serverStarted(started.getServer()));
        ForgeEvents.on(ServerStoppingEvent.class, stopping -> events.serverStopping());
        ForgeEvents.on(TickEvent.ServerTickEvent.class, ticked -> {
            if (ticked.phase == TickEvent.Phase.END) events.serverTick();
        });
        ForgeEvents.on(PlayerEvent.PlayerLoggedInEvent.class, joined -> {
            if (joined.getEntity() instanceof ServerPlayer player) events.playerJoined(player);
        });
        ForgeEvents.on(EventPriority.LOWEST, RegisterCommandsEvent.class,
                registering -> events.commandsRegistered(registering.getDispatcher()));
        ForgeVerdicts.listen();
        ForgeWorldGuards.register();
    }

    private static String versionOf(String modId) {
        return ModList.get().getModContainerById(modId).map(ModContainer::getModInfo).map(info -> info.getVersion().toString())
                .orElseThrow(() -> new IllegalStateException("Forge reports no mod " + modId));
    }
}
