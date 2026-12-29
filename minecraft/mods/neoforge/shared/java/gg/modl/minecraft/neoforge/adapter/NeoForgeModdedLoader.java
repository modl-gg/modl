package gg.modl.minecraft.neoforge.adapter;

import gg.modl.minecraft.core.boot.PlatformType;
import gg.modl.minecraft.core.boot.RuntimeLibraryLoader;
import gg.modl.minecraft.core.connection.DetectedForwarding;
import gg.modl.minecraft.core.connection.ProxyForwarding;
import gg.modl.minecraft.core.plugin.PluginInfo;
import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.minecraft.modded.ModdedRuntimeLibraries;
import gg.modl.minecraft.modded.adapter.ModdedLoader;
import gg.modl.minecraft.modded.adapter.ServerEvents;
import gg.modl.minecraft.modded.adapter.compat.VerdictPayload;
import gg.modl.minecraft.neoforge.NeoForgeModIds;
import gg.modl.minecraft.neoforge.adapter.features.NeoForgeWorldGuards;
import gg.modl.update.release.ArtifactKind;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.ModList;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import java.nio.file.Path;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

final class NeoForgeModdedLoader implements ModdedLoader {
    private static final String DISPLAY_NAME = "NeoForge";
    private static final String PAYLOAD_VERSION = "1";

    private final IEventBus modBus;

    NeoForgeModdedLoader(IEventBus modBus) {
        this.modBus = modBus;
    }

    @Override
    public PlatformType platformType() {
        return PlatformType.NEOFORGE;
    }

    @Override
    public ArtifactKind artifact() {
        return ArtifactKind.NEOFORGE;
    }

    @Override
    public String loaderModId() {
        return NeoForgeModIds.LOADER;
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
        return DISPLAY_NAME + " " + versionOf(NeoForgeModIds.LOADER) + " (MC: " + minecraftVersion() + ")";
    }

    @Override
    public String minecraftVersion() {
        return versionOf(NeoForgeModIds.MINECRAFT);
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
        if (isLoaded(NeoForgeModIds.PROXY_COMPATIBLE_FORGE)) {
            return DetectedForwarding.byMod(ProxyForwarding.PROXY_COMPATIBLE_FORGE, NeoForgeModIds.PROXY_COMPATIBLE_FORGE_NAME);
        }
        if (isLoaded(NeoForgeModIds.NEOVELOCITY)) return DetectedForwarding.byMod(ProxyForwarding.NEOVELOCITY, NeoForgeModIds.NEOVELOCITY_NAME);
        return DetectedForwarding.none();
    }

    @Override
    public RuntimeLibraryLoader loadLibraries(PluginLogger logger, Path dataFolder) {
        return ModdedRuntimeLibraries.bundled(PlatformType.NEOFORGE, logger, dataFolder, NeoForgeModdedLoader.class.getClassLoader());
    }

    @Override
    public void onServerStopping(Runnable task) {
        NeoForge.EVENT_BUS.addListener(ServerStoppingEvent.class, stopping -> task.run());
    }

    @Override
    public void listen(ServerEvents events) {
        IEventBus bus = NeoForge.EVENT_BUS;
        bus.addListener(ServerStartedEvent.class, started -> events.serverStarted(started.getServer()));
        bus.addListener(ServerStoppingEvent.class, stopping -> events.serverStopping());
        bus.addListener(ServerTickEvent.Post.class, ticked -> events.serverTick());
        bus.addListener(PlayerEvent.PlayerLoggedInEvent.class, joined -> ServerPlayers.ifServerPlayer(joined.getEntity(), events::playerJoined));
        bus.addListener(EventPriority.LOWEST, RegisterCommandsEvent.class,
                registering -> events.commandsRegistered(registering.getDispatcher()));
        modBus.addListener(RegisterPayloadHandlersEvent.class, registering -> registering.registrar(PAYLOAD_VERSION).optional()
                .playToServer(VerdictPayload.TYPE, VerdictPayload.CODEC, (verdict, context) -> { }));
        NeoForgeWorldGuards.register(bus);
    }

    private static String versionOf(String modId) {
        return ModList.get().getModContainerById(modId).map(ModContainer::getModInfo).map(info -> info.getVersion().toString())
                .orElseThrow(() -> new IllegalStateException("NeoForge reports no mod " + modId));
    }
}
