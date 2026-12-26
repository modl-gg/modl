package gg.modl.minecraft.modded.adapter.features;

import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

final class ListedPlayers {
    private ListedPlayers() {
    }

    static boolean namesHidden(PlayerGuards guards, ClientboundPlayerInfoUpdatePacket info) {
        for (ClientboundPlayerInfoUpdatePacket.Entry entry : info.entries()) {
            if (guards.isUnlistedForAnyone(entry.profileId())) return true;
        }
        return false;
    }

    static @Nullable Packet<?> infoFor(PlayerGuards guards, ServerPlayer viewer, ClientboundPlayerInfoUpdatePacket info,
                                       PlayerList players) {
        List<ServerPlayer> shown = new ArrayList<>();
        boolean hidesAny = false;
        for (ClientboundPlayerInfoUpdatePacket.Entry entry : info.entries()) {
            if (guards.hidesFromList(viewer.getUUID(), entry.profileId())) {
                hidesAny = true;
                continue;
            }
            @Nullable ServerPlayer listed = players.getPlayer(entry.profileId());
            if (listed != null) shown.add(listed);
        }
        if (!hidesAny) return info;
        return shown.isEmpty() ? null : new ClientboundPlayerInfoUpdatePacket(info.actions(), shown);
    }

    static List<ServerPlayer> visibleTo(PlayerGuards guards, ServerPlayer viewer, List<ServerPlayer> online) {
        List<ServerPlayer> visible = new ArrayList<>(online.size());
        for (ServerPlayer player : online) {
            if (!guards.hidesFromList(viewer.getUUID(), player.getUUID())) visible.add(player);
        }
        return visible;
    }
}
