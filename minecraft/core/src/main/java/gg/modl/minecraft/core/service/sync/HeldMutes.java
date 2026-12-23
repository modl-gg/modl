package gg.modl.minecraft.core.service.sync;

import gg.modl.minecraft.api.AbstractPlayer;
import gg.modl.minecraft.core.cache.Cache;
import gg.modl.minecraft.core.cache.CachedProfile;
import gg.modl.minecraft.core.mute.MuteLedger;
import org.jspecify.annotations.Nullable;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

final class HeldMutes {
    private final Map<UUID, MuteLedger.Snapshot> held;

    private HeldMutes(Map<UUID, MuteLedger.Snapshot> held) {
        this.held = held;
    }

    static HeldMutes of(Collection<AbstractPlayer> players, Cache cache) {
        Map<UUID, MuteLedger.Snapshot> held = new HashMap<>();
        for (AbstractPlayer player : players) {
            CachedProfile profile = cache.getPlayerProfile(player.getUuid());
            if (profile != null) held.put(player.getUuid(), profile.mutes().snapshot());
        }
        return new HeldMutes(held);
    }

    MuteLedger.Snapshot heldBy(UUID uuid) {
        MuteLedger.Snapshot snapshot = held.get(uuid);
        return snapshot == null ? MuteLedger.Snapshot.NONE : snapshot;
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
