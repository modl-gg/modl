package gg.modl.minecraft.fabric;

import gg.modl.minecraft.core.boot.PlatformType;
import gg.modl.minecraft.core.boot.RuntimeLibraryLoader;
import gg.modl.minecraft.core.connection.DetectedForwarding;
import gg.modl.minecraft.core.connection.ProxyForwarding;
import gg.modl.minecraft.core.plugin.PluginInfo;
import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.minecraft.fabric.compat.VerdictPayloads;
import gg.modl.minecraft.fabric.features.FabricWorldGuards;
import gg.modl.minecraft.modded.adapter.ModdedLoader;
import gg.modl.minecraft.modded.adapter.ServerEvents;
import gg.modl.minecraft.modded.adapter.compat.Ids;
import gg.modl.update.release.ArtifactKind;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.file.Path;
import java.util.Objects;
import java.util.Optional;
import net.fabricmc.loader.api.ModContainer;
import net.fabricmc.loader.api.metadata.ModOrigin;
import org.jspecify.annotations.Nullable;

final class FabricModdedLoader implements ModdedLoader {
    private static final String DISPLAY_NAME = "Fabric";
    private static final String LAST_COMMAND_PHASE = "modl:late";

    @Override
    public PlatformType platformType() {
        return PlatformType.FABRIC;
    }

    @Override
    public ArtifactKind artifact() {
        return ArtifactKind.FABRIC;
    }

    @Override
    public String loaderModId() {
        return FabricModIds.LOADER;
    }

    @Override
    public Optional<Path> modJar() {
        return FabricLoader.getInstance().getModContainer(PluginInfo.ID).map(ModContainer::getOrigin)
                .filter(origin -> origin.getKind() == ModOrigin.Kind.PATH)
                .flatMap(origin -> origin.getPaths().stream().findFirst());
    }

    @Override
    public String displayName() {
        return DISPLAY_NAME;
    }

    @Override
    public String serverVersion() {
        return "Fabric Loader " + FabricMods.versionOf(FabricModIds.LOADER) + " (MC: " + minecraftVersion() + ")";
    }

    @Override
    public String minecraftVersion() {
        return FabricMods.versionOf(FabricModIds.MINECRAFT);
    }

    @Override
    public Path serverDirectory() {
        return FabricLoader.getInstance().getGameDir();
    }

    @Override
    public Path configDirectory() {
        return FabricLoader.getInstance().getConfigDir();
    }

    @Override
    public boolean isLoaded(String modId) {
        return FabricMods.isLoaded(modId);
    }

    @Override
    public @Nullable String modVersion(String modId) {
        return FabricMods.isLoaded(modId) ? FabricMods.versionOf(modId) : null;
    }

    @Override
    public boolean hasPacketEvents() {
        return FabricMods.isLoaded(FabricModIds.PACKET_EVENTS);
    }

    @Override
    public DetectedForwarding forwarding() {
        return FabricMods.isLoaded(FabricModIds.FABRIC_PROXY_LITE)
                ? DetectedForwarding.byMod(ProxyForwarding.FABRIC_PROXY_LITE, FabricModIds.FABRIC_PROXY_LITE_NAME)
                : DetectedForwarding.none();
    }

    @Override
    public RuntimeLibraryLoader loadLibraries(PluginLogger logger, Path dataFolder) {
        return FabricRuntimeLibraries.load(logger, dataFolder);
    }

    @Override
    public void onServerStopping(Runnable task) {
        ServerLifecycleEvents.SERVER_STOPPING.register(stopping -> task.run());
    }

    @Override
    public void listen(ServerEvents events) {
        ServerLifecycleEvents.SERVER_STARTED.register(events::serverStarted);
        ServerLifecycleEvents.SERVER_STOPPING.register(stopping -> events.serverStopping());
        ServerTickEvents.END_SERVER_TICK.register(ticked -> events.serverTick());
        ServerPlayConnectionEvents.JOIN.register((handler, sender, joined) -> events.playerJoined(handler.player));
        registerCommandsLast((dispatcher, registries, environment) -> events.commandsRegistered(dispatcher));
        VerdictPayloads.listen();
        FabricWorldGuards.register();
    }

    static void registerCommandsLast(CommandRegistrationCallback commands) {
        var last = Objects.requireNonNull(Ids.parse(LAST_COMMAND_PHASE));
        CommandRegistrationCallback.EVENT.addPhaseOrdering(Event.DEFAULT_PHASE, last);
        CommandRegistrationCallback.EVENT.register(last, commands);
    }
}
