package gg.modl.minecraft.core.voice;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class VoiceProcessingNotice implements VoiceSessions {
    private final VoicePlayers players;
    private final VoiceTexts texts;
    private final Set<UUID> inVoice = ConcurrentHashMap.newKeySet();
    private final Set<UUID> noticed = ConcurrentHashMap.newKeySet();
    private final Set<UUID> dispatching = ConcurrentHashMap.newKeySet();
    private volatile boolean active;

    public VoiceProcessingNotice(VoicePlayers players, VoiceTexts texts) {
        this.players = players;
        this.texts = texts;
    }

    public boolean admitted(UUID player) {
        return noticed.contains(player);
    }

    public boolean active() {
        return active;
    }

    public void setActive(boolean processing) {
        boolean turnedOn = processing && !active;
        active = processing;
        if (!turnedOn) return;
        for (UUID player : inVoice) notifyOnce(player);
    }

    @Override
    public void connected(UUID player) {
        inVoice.add(player);
        if (active) notifyOnce(player);
    }

    @Override
    public void disconnected(UUID player) {
        inVoice.remove(player);
    }

    public void playerLeft(UUID player) {
        inVoice.remove(player);
        noticed.remove(player);
        dispatching.remove(player);
    }

    private void notifyOnce(UUID player) {
        if (noticed.contains(player) || !dispatching.add(player)) return;
        players.runForPlayer(player, () -> {
            try {
                players.sendMessage(player, texts.processingNotice());
                if (dispatching.contains(player)) noticed.add(player);
            } finally {
                dispatching.remove(player);
            }
        });
    }
}
