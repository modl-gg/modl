package gg.modl.minecraft.modded.adapter.menu;

import dev.simplix.cirrus.player.CirrusPlayerWrapper;
import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.minecraft.modded.adapter.ModdedLoader;
import gg.modl.minecraft.modded.adapter.ModdedServer;
import net.minecraft.server.level.ServerPlayer;
import org.jspecify.annotations.Nullable;

import java.util.UUID;

public final class ModdedMenus {
    private final ModdedServer server;
    private final ModdedLoader loader;
    private final PluginLogger logger;
    private volatile @Nullable PacketMenus menus;

    public ModdedMenus(ModdedLoader loader, ModdedServer server, PluginLogger logger) {
        this.loader = loader;
        this.server = server;
        this.logger = logger;
    }

    public void start() {
        if (menus != null || !loader.hasPacketEvents()) return;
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
