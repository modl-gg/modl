package gg.modl.minecraft.core.voice;

import gg.modl.minecraft.core.text.ChatText;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

final class RecordingVoicePlayers implements VoicePlayers {
    final List<Runnable> scheduled = new ArrayList<>();
    final List<UUID> actionBars = new ArrayList<>();
    final List<UUID> messages = new ArrayList<>();
    boolean runImmediately = true;

    @Override
    public void runForPlayer(UUID player, Runnable task) {
        if (runImmediately) task.run();
        else scheduled.add(task);
    }

    @Override
    public void sendActionBar(UUID player, ChatText text) {
        actionBars.add(player);
    }

    @Override
    public void sendMessage(UUID player, ChatText text) {
        messages.add(player);
    }

    void runScheduled() {
        List<Runnable> pending = new ArrayList<>(scheduled);
        scheduled.clear();
        for (Runnable task : pending) task.run();
    }
}
