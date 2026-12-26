package gg.modl.minecraft.features.voice.evidence;

import gg.modl.minecraft.features.FeaturePlayer;
import gg.modl.minecraft.features.FeaturePlayerProvider;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.UUID;

class FixedOnlinePlayers implements FeaturePlayerProvider {
    private final Set<UUID> online;

    FixedOnlinePlayers(Set<UUID> online) {
        this.online = online;
    }

    @Override
    public Collection<FeaturePlayer> getOnlinePlayers() {
        List<FeaturePlayer> players = new ArrayList<>();
        for (UUID uuid : online) players.add(player(uuid));
        return players;
    }

    @Override
    public boolean isOnline(UUID uuid) {
        return online.contains(uuid);
    }

    @Override
    public boolean dispatchConsoleCommand(String command) {
        return false;
    }

    private static FeaturePlayer player(UUID uuid) {
        return new FeaturePlayer() {
            @Override
            public UUID getUniqueId() {
                return uuid;
            }

            @Override
            public String getName() {
                return "Player" + uuid.getLeastSignificantBits();
            }
        };
    }
}
