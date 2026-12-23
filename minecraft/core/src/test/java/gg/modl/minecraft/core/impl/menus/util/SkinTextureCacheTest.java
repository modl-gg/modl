package gg.modl.minecraft.core.impl.menus.util;

import gg.modl.minecraft.core.cache.Cache;
import gg.modl.minecraft.core.cache.CachedProfileRegistry;
import gg.modl.minecraft.core.integration.mojang.WebPlayer;
import gg.modl.minecraft.core.mute.MuteLedgers;
import org.junit.jupiter.api.Test;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class SkinTextureCacheTest {
    private static final UUID PLAYER = UUID.fromString("5f1e2d3c-4b5a-4987-8a6b-5c4d3e2f1a0b");

    private final Cache cache = new Cache(new CachedProfileRegistry(MuteLedgers.unscheduled()));
    private final AtomicLong now = new AtomicLong(1_000_000L);
    private final AtomicInteger lookups = new AtomicInteger();

    @Test
    void aSecondRequestWhileTheFirstIsPendingDoesNotLookUpAgain() {
        CompletableFuture<WebPlayer> pending = new CompletableFuture<>();
        SkinTextureCache textures = textures(pending);

        textures.request(cache, PLAYER);
        textures.request(cache, PLAYER);

        assertEquals(1, lookups.get());

        pending.complete(new WebPlayer("modltarget", PLAYER, "skin-id", "texture-value", true));

        assertEquals("texture-value", cache.getSkinTexture(PLAYER));
    }

    @Test
    void aProfileWithoutATextureIsNotLookedUpAgainInsideTheRetryWindow() {
        SkinTextureCache textures = textures(CompletableFuture.completedFuture(WebPlayer.invalid()));

        textures.request(cache, PLAYER);
        now.addAndGet(SkinTextureCache.MISS_RETRY_MILLIS - 1);
        textures.request(cache, PLAYER);

        assertEquals(1, lookups.get());
        assertNull(cache.getSkinTexture(PLAYER));
    }

    @Test
    void aFailedLookupIsRetriedOnlyAfterTheRetryWindow() {
        CompletableFuture<WebPlayer> failed = new CompletableFuture<>();
        failed.completeExceptionally(new IllegalStateException("unavailable"));
        SkinTextureCache textures = textures(failed);

        textures.request(cache, PLAYER);
        textures.request(cache, PLAYER);
        now.addAndGet(SkinTextureCache.MISS_RETRY_MILLIS);
        textures.request(cache, PLAYER);

        assertEquals(2, lookups.get());
    }

    @Test
    void aRefusedLookupCountsAsAMiss() {
        SkinTextureCache textures = new SkinTextureCache(uuid -> {
            lookups.incrementAndGet();
            throw new RejectedExecutionException("queue full");
        }, now::get);

        textures.request(cache, PLAYER);
        textures.request(cache, PLAYER);

        assertEquals(1, lookups.get());
    }

    @Test
    void forgettingClearsRememberedMisses() {
        SkinTextureCache textures = textures(CompletableFuture.completedFuture(WebPlayer.invalid()));

        textures.request(cache, PLAYER);
        textures.forget();
        textures.request(cache, PLAYER);

        assertEquals(2, lookups.get());
    }

    private SkinTextureCache textures(CompletableFuture<WebPlayer> result) {
        return new SkinTextureCache(uuid -> {
            lookups.incrementAndGet();
            return result;
        }, now::get);
    }
}
