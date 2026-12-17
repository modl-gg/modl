package gg.modl.minecraft.core.service.sync;

import gg.modl.minecraft.api.AbstractPlayer;
import gg.modl.minecraft.api.SimplePunishment;
import gg.modl.minecraft.core.cache.Cache;
import gg.modl.minecraft.core.cache.CachedProfile;
import org.jspecify.annotations.Nullable;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

final class HeldMutes {
    private final Map<UUID, SimplePunishment> held;

    private HeldMutes(Map<UUID, SimplePunishment> held) {
        this.held = held;
    }

    static HeldMutes of(Collection<AbstractPlayer> players, Cache cache) {
        Map<UUID, SimplePunishment> held = new HashMap<>();
        for (AbstractPlayer player : players) {
            CachedProfile profile = cache.getPlayerProfile(player.getUuid());
            SimplePunishment mute = profile == null ? null : profile.getActiveMute();
            if (mute != null) held.put(player.getUuid(), mute);
        }
        return new HeldMutes(held);
    }

    @Nullable SimplePunishment heldBy(UUID uuid) {
        return held.get(uuid);
    }

    static @Nullable UUID uuidOf(@Nullable String value) {
        if (value == null) return null;
        try {
            return UUID.fromString(value);
        } catch (IllegalArgumentException malformed) {
            return null;
        }
    }
}
