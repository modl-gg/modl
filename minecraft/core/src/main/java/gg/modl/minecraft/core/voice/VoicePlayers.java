package gg.modl.minecraft.core.voice;

import gg.modl.minecraft.core.text.ChatText;

import java.util.UUID;

public interface VoicePlayers {
    void runForPlayer(UUID player, Runnable task);

    void sendActionBar(UUID player, ChatText text);

    void sendMessage(UUID player, ChatText text);

    boolean hasPermission(UUID player, String node);
}
