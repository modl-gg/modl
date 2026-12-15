package gg.modl.minecraft.fabric.features;

import gg.modl.minecraft.fabric.FabricServer;
import gg.modl.minecraft.fabric.compat.Ids;
import gg.modl.minecraft.fabric.compat.Profiles;
import gg.modl.minecraft.fabric.text.FabricText;
import gg.modl.minecraft.features.FeaturePlayer;
import gg.modl.minecraft.features.FeaturePlayerProvider;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

final class FabricFeaturePlayers implements FeaturePlayerProvider {
    private final FabricServer server;

    FabricFeaturePlayers(FabricServer server) {
        this.server = server;
    }

    @Override
    public Collection<FeaturePlayer> getOnlinePlayers() {
        List<FeaturePlayer> players = new ArrayList<>();
        for (ServerPlayer player : server.players()) players.add(new OnlinePlayer(server, player.getUUID()));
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
        server.execute(() -> running.getCommands().performPrefixedCommand(FabricServer.consoleSource(running), command));
        return true;
    }

    private static final class OnlinePlayer implements FeaturePlayer {
        private final FabricServer server;
        private final UUID uuid;
        private final String name;

        private OnlinePlayer(FabricServer server, UUID uuid) {
            this.server = server;
            this.uuid = uuid;
            ServerPlayer player = server.player(uuid);
            this.name = player == null ? "" : Profiles.name(player.getGameProfile());
        }

        @Override
        public UUID getUniqueId() {
            return uuid;
        }

        @Override
        public String getName() {
            return name;
        }

        @Override
        public void sendMessage(String message) {
            server.execute(() -> {
                ServerPlayer player = server.player(uuid);
                if (player != null) player.sendSystemMessage(FabricText.colored(message));
            });
        }

        @Override
        public boolean isOnline() {
            return server.player(uuid) != null;
        }

        @Override
        public int getEntityId() {
            ServerPlayer player = server.player(uuid);
            return player == null ? -1 : player.getId();
        }

        @Override
        public double getX() {
            ServerPlayer player = server.player(uuid);
            return player == null ? 0 : player.getX();
        }

        @Override
        public double getY() {
            ServerPlayer player = server.player(uuid);
            return player == null ? 0 : player.getY();
        }

        @Override
        public double getZ() {
            ServerPlayer player = server.player(uuid);
            return player == null ? 0 : player.getZ();
        }

        @Override
        public float getYaw() {
            ServerPlayer player = server.player(uuid);
            return player == null ? 0 : player.getYRot();
        }

        @Override
        public float getPitch() {
            ServerPlayer player = server.player(uuid);
            return player == null ? 0 : player.getXRot();
        }

        @Override
        public String getWorldName() {
            ServerPlayer player = server.player(uuid);
            return player == null ? "" : Ids.levelId(player.level());
        }
    }
}
