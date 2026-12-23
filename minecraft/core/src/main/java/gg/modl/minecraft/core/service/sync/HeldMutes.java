package gg.modl.minecraft.core.service.sync;

import gg.modl.minecraft.api.MuteSlot;
import gg.modl.minecraft.api.AbstractPlayer;
import gg.modl.minecraft.api.SimplePunishment;
import gg.modl.minecraft.core.cache.Cache;
import gg.modl.minecraft.core.cache.CachedProfile;
import gg.modl.minecraft.core.mute.MuteSnapshot;
import org.jspecify.annotations.Nullable;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

final class HeldMutes {
    private final Map<UUID, MuteSnapshot> held;

    private HeldMutes(Map<UUID, MuteSnapshot> held) {
        this.held = held;
    }

    static HeldMutes of(Collection<AbstractPlayer> players, Cache cache) {
        Map<UUID, MuteSnapshot> held = new HashMap<>();
        for (AbstractPlayer player : players) {
            CachedProfile profile = cache.getPlayerProfile(player.getUuid());
            MuteSnapshot mutes = profile == null ? MuteSnapshot.none() : profile.mutes().snapshot();
            if (!mutes.isEmpty()) held.put(player.getUuid(), mutes);
        }
        return new HeldMutes(held);
    }

    @Nullable SimplePunishment heldBy(UUID uuid, MuteSlot slot) {
        MuteSnapshot mutes = held.get(uuid);
        return mutes == null ? null : mutes.in(slot);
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
