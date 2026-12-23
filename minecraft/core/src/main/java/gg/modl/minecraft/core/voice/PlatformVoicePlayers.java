package gg.modl.minecraft.core.voice;

import gg.modl.minecraft.core.PlatformMessaging;
import gg.modl.minecraft.core.Scheduler;
import gg.modl.minecraft.core.text.ChatText;

import java.util.UUID;
import java.util.function.BiPredicate;

public final class PlatformVoicePlayers implements VoicePlayers {
    private final Scheduler scheduler;
    private final PlatformMessaging messaging;
    private final BiPredicate<UUID, String> permissions;

    public PlatformVoicePlayers(Scheduler scheduler, PlatformMessaging messaging, BiPredicate<UUID, String> permissions) {
        this.scheduler = scheduler;
        this.messaging = messaging;
        this.permissions = permissions;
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

    @Override
    public boolean hasPermission(UUID player, String node) {
        return permissions.test(player, node);
    }
}
