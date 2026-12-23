package gg.modl.minecraft.core.service.sync;

import gg.modl.minecraft.api.AbstractPlayer;
import gg.modl.minecraft.api.SimplePunishment;
import gg.modl.minecraft.api.http.response.SyncResponse;
import gg.modl.minecraft.core.cache.Cache;
import gg.modl.minecraft.core.cache.CachedProfile;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

final class HeldMutes {
    private final Map<UUID, List<SimplePunishment>> held;

    private HeldMutes(Map<UUID, List<SimplePunishment>> held) {
        this.held = held;
    }

    static HeldMutes of(Collection<AbstractPlayer> players, Cache cache) {
        List<UUID> uuids = new ArrayList<>(players.size());
        for (AbstractPlayer player : players) uuids.add(player.getUuid());
        return ofPlayers(uuids, cache);
    }

    static HeldMutes ofInForce(Collection<SyncResponse.InForce> snapshot, Cache cache) {
        List<UUID> uuids = new ArrayList<>(snapshot.size());
        for (SyncResponse.InForce inForce : snapshot) {
            UUID uuid = uuidOf(inForce.getMinecraftUuid());
            if (uuid != null) uuids.add(uuid);
        }
        return ofPlayers(uuids, cache);
    }

    private static HeldMutes ofPlayers(Collection<UUID> players, Cache cache) {
        Map<UUID, List<SimplePunishment>> held = new HashMap<>();
        for (UUID player : players) {
            CachedProfile profile = cache.getPlayerProfile(player);
            List<SimplePunishment> mutes = profile == null ? Collections.<SimplePunishment>emptyList() : profile.mutes().heldMutes();
            if (!mutes.isEmpty()) held.put(player, mutes);
        }
        return new HeldMutes(held);
    }

    List<SimplePunishment> heldBy(UUID uuid) {
        List<SimplePunishment> mutes = held.get(uuid);
        return mutes == null ? Collections.<SimplePunishment>emptyList() : mutes;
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
