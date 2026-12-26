package gg.modl.minecraft.core.impl.menus.util;

import java.util.concurrent.RejectedExecutionException;
import gg.modl.minecraft.core.util.Throwables;
import dev.simplix.cirrus.item.CirrusItem;
import gg.modl.minecraft.core.PluginServices;
import gg.modl.minecraft.core.cache.Cache;
import gg.modl.minecraft.core.integration.mojang.MojangProfiles;
import gg.modl.minecraft.core.integration.mojang.WebPlayer;
import org.jspecify.annotations.Nullable;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import java.util.function.LongSupplier;

public final class SkinTextureCache {
    static final long MISS_RETRY_MILLIS = TimeUnit.MINUTES.toMillis(10);
    static final int MAX_REMEMBERED_MISSES = 4096;
    private static final SkinTextureCache SHARED =
            new SkinTextureCache(uuid -> MojangProfiles.client().get(uuid), System::currentTimeMillis);

    private final Function<UUID, CompletableFuture<WebPlayer>> lookup;
    private final LongSupplier clock;
    private final Set<UUID> inFlight = ConcurrentHashMap.newKeySet();
    private final Object missLock = new Object();
    private final Map<UUID, Long> misses = new LinkedHashMap<UUID, Long>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<UUID, Long> eldest) {
            return size() > MAX_REMEMBERED_MISSES;
        }
    };

    SkinTextureCache(Function<UUID, CompletableFuture<WebPlayer>> lookup, LongSupplier clock) {
        this.lookup = lookup;
        this.clock = clock;
    }

    public static SkinTextureCache shared() {
        return SHARED;
    }

    public static void ensureCached(@Nullable UUID uuid) {
        if (uuid == null) return;
        Cache cache = PluginServices.cache();
        if (cache.getSkinTexture(uuid) != null) return;
        SHARED.request(cache, uuid);
    }

    public static CirrusItem applyCached(CirrusItem item, @Nullable UUID uuid) {
        if (uuid == null) return item;
        String texture = PluginServices.cache().getSkinTexture(uuid);
        return texture != null ? item.texture(texture) : item;
    }

    public static CirrusItem applyCachedOrFetch(CirrusItem item, @Nullable UUID uuid) {
        if (uuid == null) return item;
        return SHARED.applyOrRequest(PluginServices.cache(), item, uuid);
    }

    public static void shutdown() {
        SHARED.forget();
    }

    CirrusItem applyOrRequest(Cache cache, CirrusItem item, UUID uuid) {
        String texture = cache.getSkinTexture(uuid);
        if (texture != null) return item.texture(texture);
        request(cache, uuid);
        return item;
    }

    void request(Cache cache, UUID uuid) {
        if (recentlyMissed(uuid) || !inFlight.add(uuid)) return;
        startLookup(uuid)
                .thenAccept(player -> settle(cache, uuid, player))
                .exceptionally(unavailable -> {
                    if (Throwables.rootCause(unavailable) instanceof RejectedExecutionException) inFlight.remove(uuid);
                    else settle(cache, uuid, null);
                    return null;
                });
    }

    private void settle(Cache cache, UUID uuid, @Nullable WebPlayer player) {
        try {
            String texture = player != null && player.isValid() ? player.getTextureValue() : null;
            if (texture != null) cache.cacheSkinTexture(uuid, texture);
            else recordMiss(uuid);
        } finally {
            inFlight.remove(uuid);
        }
    }

    void forget() {
        inFlight.clear();
        synchronized (missLock) {
            misses.clear();
        }
    }

    private CompletableFuture<WebPlayer> startLookup(UUID uuid) {
        try {
            return lookup.apply(uuid);
        } catch (RuntimeException unavailable) {
            CompletableFuture<WebPlayer> failed = new CompletableFuture<>();
            failed.completeExceptionally(unavailable);
            return failed;
        }
    }

    private boolean recentlyMissed(UUID uuid) {
        synchronized (missLock) {
            Long missedAt = misses.get(uuid);
            if (missedAt == null) return false;
            if (clock.getAsLong() - missedAt < MISS_RETRY_MILLIS) return true;
            misses.remove(uuid);
            return false;
        }
    }

    private void recordMiss(UUID uuid) {
        synchronized (missLock) {
            misses.put(uuid, clock.getAsLong());
        }
    }
}
