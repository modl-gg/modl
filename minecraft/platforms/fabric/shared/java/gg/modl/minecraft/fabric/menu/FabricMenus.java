package gg.modl.minecraft.fabric.menu;

import dev.simplix.cirrus.player.CirrusPlayerWrapper;
import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.minecraft.fabric.FabricModIds;
import gg.modl.minecraft.fabric.FabricMods;
import gg.modl.minecraft.fabric.FabricServer;
import net.minecraft.server.level.ServerPlayer;
import org.jspecify.annotations.Nullable;

import java.util.UUID;

public final class FabricMenus {
    private final FabricServer server;
    private final PluginLogger logger;
    private volatile @Nullable PacketMenus menus;

    private FabricMenus(FabricServer server, PluginLogger logger) {
        this.server = server;
        this.logger = logger;
    }

    public static FabricMenus detect(FabricServer server, PluginLogger logger) {
        return new FabricMenus(server, logger);
    }

    public void start() {
        if (menus != null || !FabricMods.isLoaded(FabricModIds.PACKET_EVENTS)) return;
        try {
            menus = PacketMenus.start(server);
        } catch (RuntimeException | LinkageError failure) {
            logger.warning("modl menus are unavailable because PacketEvents could not be used", failure);
        }
    }

    public boolean available() {
        return menus != null;
    }

    public @Nullable CirrusPlayerWrapper wrap(ServerPlayer player) {
        PacketMenus running = menus;
        return running == null ? null : running.wrap(player);
    }

    public void left(UUID uuid) {
        PacketMenus running = menus;
        if (running != null) running.forget(uuid);
    }

    public void close() {
        PacketMenus running = menus;
        menus = null;
        if (running != null) running.close();
    }
}
