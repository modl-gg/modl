package gg.modl.minecraft.modded.adapter.features;

import gg.modl.minecraft.features.FeaturePlayer;
import gg.modl.minecraft.features.FeaturePlayerProvider;
import gg.modl.minecraft.modded.adapter.ModdedServer;
import gg.modl.minecraft.modded.adapter.compat.Profiles;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

final class ModdedFeaturePlayers implements FeaturePlayerProvider {
    private final ModdedServer server;

    ModdedFeaturePlayers(ModdedServer server) {
        this.server = server;
    }

    @Override
    public Collection<FeaturePlayer> getOnlinePlayers() {
        List<FeaturePlayer> players = new ArrayList<>();
        for (ServerPlayer player : server.players()) players.add(new OnlinePlayer(player));
        return players;
    }

    @Override
    public boolean isOnline(UUID uuid) {
        return server.player(uuid) != null;
    }

    @Override
    public boolean dispatchConsoleCommand(String command) {
        MinecraftServer running = server.current();
        if (running == null) return false;
        server.execute(() -> running.getCommands().performPrefixedCommand(ModdedServer.consoleSource(running), command));
        return true;
    }

    private static final class OnlinePlayer implements FeaturePlayer {
        private final UUID uuid;
        private final String name;

        private OnlinePlayer(ServerPlayer player) {
            this.uuid = player.getUUID();
            this.name = Profiles.name(player.getGameProfile());
        }

        @Override
        public UUID getUniqueId() {
            return uuid;
        }

        @Override
        public String getName() {
            return name;
        }
    }
}
