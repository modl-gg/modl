package gg.modl.minecraft.modded.adapter.features;

import gg.modl.minecraft.features.staffmode.ScoreboardContent;
import net.minecraft.server.level.ServerPlayer;

import java.util.UUID;

interface Sidebar {
    Sidebar NONE = new Sidebar() {
        @Override
        public void show(ServerPlayer player, ScoreboardContent content) {
        }

        @Override
        public void update(ServerPlayer player, ScoreboardContent content) {
        }

        @Override
        public void hide(ServerPlayer player) {
        }

        @Override
        public void forget(UUID uuid) {
        }

        @Override
        public void forgetAll() {
        }
    };

    void show(ServerPlayer player, ScoreboardContent content);

    void update(ServerPlayer player, ScoreboardContent content);

    void hide(ServerPlayer player);

    void forget(UUID uuid);

    void forgetAll();
}
