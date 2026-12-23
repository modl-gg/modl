package gg.modl.minecraft.core.voice;

import gg.modl.minecraft.core.PlatformMessaging;
import gg.modl.minecraft.core.Scheduler;
import gg.modl.minecraft.core.text.ChatText;

import java.util.UUID;

public final class PlatformVoicePlayers implements VoicePlayers {
    private final Scheduler scheduler;
    private final PlatformMessaging messaging;

    public PlatformVoicePlayers(Scheduler scheduler, PlatformMessaging messaging) {
        this.scheduler = scheduler;
        this.messaging = messaging;
    }

    @Override
    public void runForPlayer(UUID player, Runnable task) {
        scheduler.runForPlayer(player, task);
    }

    @Override
    public void sendActionBar(UUID player, ChatText text) {
        messaging.sendActionBar(player, text);
    }

    @Override
    public void sendMessage(UUID player, ChatText text) {
        messaging.sendMessage(player, text);
    }
}
