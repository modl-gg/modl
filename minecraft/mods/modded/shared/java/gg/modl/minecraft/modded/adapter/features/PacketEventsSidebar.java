package gg.modl.minecraft.modded.adapter.features;

import gg.modl.minecraft.features.staffmode.PacketSidebar;
import gg.modl.minecraft.features.staffmode.ScoreboardContent;
import net.minecraft.server.level.ServerPlayer;

import java.util.UUID;

final class PacketEventsSidebar implements Sidebar {
    private final PacketSidebar sidebar;

    PacketEventsSidebar(String objectiveName) {
        this.sidebar = new PacketSidebar(objectiveName);
    }

    @Override
    public void show(ServerPlayer player, ScoreboardContent content) {
        sidebar.show(player.getUUID(), player, content);
    }

    @Override
    public void update(ServerPlayer player, ScoreboardContent content) {
        sidebar.update(player.getUUID(), player, content);
    }

    @Override
    public void hide(ServerPlayer player) {
        sidebar.hide(player.getUUID(), player);
    }

    @Override
    public void forget(UUID uuid) {
        sidebar.forget(uuid);
    }

    @Override
    public void forgetAll() {
        sidebar.forgetAll();
    }
}
