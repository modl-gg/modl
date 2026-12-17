package gg.modl.minecraft.core.service.sync;

import gg.modl.minecraft.api.AbstractPlayer;
import gg.modl.minecraft.api.SimplePunishment;
import gg.modl.minecraft.api.http.response.SyncResponse;
import gg.modl.minecraft.core.cache.Cache;
import gg.modl.minecraft.core.cache.CachedProfile;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

final class HeldMutes {
    private final List<Held> held;

    private HeldMutes(List<Held> held) {
        this.held = held;
    }

    static HeldMutes of(Collection<AbstractPlayer> players, Cache cache) {
        List<Held> held = new ArrayList<>();
        for (AbstractPlayer player : players) {
            CachedProfile profile = cache.getPlayerProfile(player.getUuid());
            if (profile == null) continue;
            SimplePunishment mute = profile.getActiveMute();
            if (mute != null) held.add(new Held(player.getUuid(), profile, mute));
        }
        return new HeldMutes(held);
    }

    void reconcile(List<SyncResponse.PendingPunishment> inForce) {
        Map<UUID, SimplePunishment> mutesInForce = mutesByPlayer(inForce);
        for (Held entry : held) entry.profile.replaceMuteIfStill(entry.mute, mutesInForce.get(entry.uuid));
    }

    private static Map<UUID, SimplePunishment> mutesByPlayer(List<SyncResponse.PendingPunishment> inForce) {
        Map<UUID, SimplePunishment> mutes = new HashMap<>();
        for (SyncResponse.PendingPunishment pending : inForce) {
            SimplePunishment punishment = pending.getPunishment();
            UUID uuid = uuidOf(pending.getMinecraftUuid());
            if (uuid != null && punishment != null && punishment.isMute()) mutes.put(uuid, punishment);
        }
        return mutes;
    }

    private static @Nullable UUID uuidOf(@Nullable String value) {
        if (value == null) return null;
        try {
            return UUID.fromString(value);
        } catch (IllegalArgumentException malformed) {
            return null;
        }
    }

    private static final class Held {
        private final UUID uuid;
        private final CachedProfile profile;
        private final SimplePunishment mute;

        private Held(UUID uuid, CachedProfile profile, SimplePunishment mute) {
            this.uuid = uuid;
            this.profile = profile;
            this.mute = mute;
        }
    }
}
