package gg.modl.minecraft.features.voice.evidence;

import gg.modl.minecraft.core.text.ChatText;
import gg.modl.minecraft.core.voice.VoicePlayers;

import java.util.UUID;

final class ImmediateVoicePlayers implements VoicePlayers {
    @Override
    public void runForPlayer(UUID player, Runnable task) {
        task.run();
    }

    @Override
    public void sendActionBar(UUID player, ChatText text) {
    }

    @Override
    public void sendMessage(UUID player, ChatText text) {
    }
}
