package gg.modl.minecraft.core.voice;

import java.util.Collection;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class VoiceExemptions {
    public static final String NODE = "modl.voice.exempt";

    private final VoicePlayers players;
    private final Set<UUID> byNode = ConcurrentHashMap.newKeySet();
    private final Set<UUID> byFlag = ConcurrentHashMap.newKeySet();

    public VoiceExemptions(VoicePlayers players) {
        this.players = players;
    }

    public boolean isExempt(UUID player) {
        return byNode.contains(player) || byFlag.contains(player);
    }

    public void refresh(UUID player) {
        players.runForPlayer(player, () -> {
            if (players.hasPermission(player, NODE)) byNode.add(player);
            else byNode.remove(player);
        });
    }

    public void flagged(UUID player, boolean exempt) {
        if (exempt) byFlag.add(player);
        else byFlag.remove(player);
    }

    public void replaceFlags(Collection<UUID> exempt) {
        byFlag.retainAll(exempt);
        byFlag.addAll(exempt);
    }

    public void playerLeft(UUID player) {
        byNode.remove(player);
        byFlag.remove(player);
    }
}
