package gg.modl.minecraft.core.voice;

import gg.modl.minecraft.core.text.ChatText;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

final class RecordingVoicePlayers implements VoicePlayers {
    final List<Runnable> scheduled = new ArrayList<>();
    final List<UUID> actionBars = new ArrayList<>();
    final List<UUID> messages = new ArrayList<>();
    final Set<String> granted = new HashSet<>();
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

    @Override
    public boolean hasPermission(UUID player, String node) {
        return granted.contains(player + " " + node);
    }

    void runScheduled() {
        List<Runnable> pending = new ArrayList<>(scheduled);
        scheduled.clear();
        for (Runnable task : pending) task.run();
    }
}
