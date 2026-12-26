package gg.modl.minecraft.modded.adapter.features;

import gg.modl.minecraft.modded.adapter.mixin.PlayerInfoUpdateAccess;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import net.minecraft.server.level.ServerPlayer;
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

    static @Nullable Packet<?> infoFor(PlayerGuards guards, ServerPlayer viewer, ClientboundPlayerInfoUpdatePacket info) {
        List<ClientboundPlayerInfoUpdatePacket.Entry> shown = entriesFor(guards, viewer, info);
        if (shown.size() == info.entries().size()) return info;
        return shown.isEmpty() ? null : withEntries(info, shown);
    }

    static List<ClientboundPlayerInfoUpdatePacket.Entry> entriesFor(PlayerGuards guards, ServerPlayer viewer,
                                                                    ClientboundPlayerInfoUpdatePacket info) {
        List<ClientboundPlayerInfoUpdatePacket.Entry> shown = new ArrayList<>(info.entries().size());
        for (ClientboundPlayerInfoUpdatePacket.Entry entry : info.entries()) {
            if (!guards.hidesFromList(viewer.getUUID(), entry.profileId())) shown.add(entry);
        }
        return shown;
    }

    private static ClientboundPlayerInfoUpdatePacket withEntries(ClientboundPlayerInfoUpdatePacket info,
                                                                 List<ClientboundPlayerInfoUpdatePacket.Entry> entries) {
        ClientboundPlayerInfoUpdatePacket update = new ClientboundPlayerInfoUpdatePacket(info.actions(), List.of());
        ((PlayerInfoUpdateAccess) update).modl$setEntries(entries);
        return update;
    }

    static List<ServerPlayer> visibleTo(PlayerGuards guards, ServerPlayer viewer, List<ServerPlayer> online) {
        List<ServerPlayer> visible = new ArrayList<>(online.size());
        for (ServerPlayer player : online) {
            if (!guards.hidesFromList(viewer.getUUID(), player.getUUID())) visible.add(player);
        }
        return visible;
    }
}
