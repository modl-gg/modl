package gg.modl.minecraft.modded.adapter.features;

import gg.modl.minecraft.core.text.ChatText;
import gg.modl.minecraft.features.freeze.FreezeDrift;
import gg.modl.minecraft.features.freeze.FreezeOps;
import gg.modl.minecraft.modded.adapter.ModdedServer;
import gg.modl.minecraft.modded.adapter.compat.Ids;
import gg.modl.minecraft.modded.adapter.compat.Teleports;
import gg.modl.minecraft.modded.adapter.text.ModdedText;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import org.jspecify.annotations.Nullable;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

final class ModdedFreeze implements FreezeOps {
    private final ModdedServer server;
    private final Map<UUID, Anchor> anchors = new ConcurrentHashMap<>();

    ModdedFreeze(ModdedServer server) {
        this.server = server;
    }

    @Override
    public void sendMessage(UUID uuid, ChatText message) {
        server.execute(() -> {
            ServerPlayer player = server.player(uuid);
            if (player != null) player.sendSystemMessage(ModdedText.colored(message));
        });
    }

    @Override
    public void onFrozen(UUID target) {
        server.execute(() -> {
            ServerPlayer player = server.player(target);
            if (player == null) return;
            anchors.put(target, Anchor.of(player));
            if (player.isPassenger()) player.stopRiding();
        });
    }

    @Override
    public void onUnfrozen(UUID target) {
        anchors.remove(target);
    }

    void tick(Set<UUID> frozen) {
        for (UUID uuid : frozen) {
            ServerPlayer player = server.player(uuid);
            if (player == null) continue;
            if (player.isPassenger()) player.stopRiding();
            Anchor anchor = anchors.get(uuid);
            if (anchor == null) {
                anchors.put(uuid, Anchor.of(player));
            } else if (!anchor.holds(player)) {
                anchor.returnTo(player, server);
            }
        }
    }

    void respawned(ServerPlayer player, boolean frozen) {
        if (frozen) anchors.put(player.getUUID(), Anchor.of(player));
    }

    void left(UUID uuid) {
        anchors.remove(uuid);
    }

    void clear() {
        anchors.clear();
    }

    private static final class Anchor {
        private final String levelId;
        private final double x;
        private final double y;
        private final double z;

        private Anchor(String levelId, double x, double y, double z) {
            this.levelId = levelId;
            this.x = x;
            this.y = y;
            this.z = z;
        }

        static Anchor of(ServerPlayer player) {
            return new Anchor(Ids.levelId(player.level()), player.getX(), player.getY(), player.getZ());
        }

        boolean holds(ServerPlayer player) {
            return levelId.equals(Ids.levelId(player.level()))
                    && !FreezeDrift.exceeded(player.getX() - x, player.getY() - y, player.getZ() - z);
        }

        void returnTo(ServerPlayer player, ModdedServer server) {
            @Nullable ServerLevel level = Ids.findLevel(server.current(), levelId);
            if (level == null) return;
            Teleports.teleport(player, level, x, y, z, player.getYRot(), player.getXRot());
        }
    }
}
