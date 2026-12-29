package gg.modl.minecraft.modded.adapter;

import gg.modl.minecraft.core.text.ChatText;
import gg.modl.minecraft.modded.adapter.text.ModdedText;
import net.minecraft.server.level.ServerPlayer;

import java.util.UUID;

public final class ModdedPlayerMessages {
    private final ModdedServer server;

    public ModdedPlayerMessages(ModdedServer server) {
        this.server = server;
    }

    public void sendMessage(UUID uuid, ChatText message) {
        ServerPlayer player = server.player(uuid);
        if (player != null) player.sendSystemMessage(ModdedText.colored(message));
    }

    public void sendActionBar(UUID uuid, ChatText message) {
        ServerPlayer player = server.player(uuid);
        if (player != null) player.sendSystemMessage(ModdedText.colored(message), true);
    }
}
