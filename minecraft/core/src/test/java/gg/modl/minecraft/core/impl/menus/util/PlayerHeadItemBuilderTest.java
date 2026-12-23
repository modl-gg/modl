package gg.modl.minecraft.core.impl.menus.util;

import gg.modl.minecraft.core.mute.MuteLedgers;
import gg.modl.minecraft.core.support.LegacyLines;
import gg.modl.minecraft.core.text.ChatText;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import dev.simplix.cirrus.item.CirrusItem;
import gg.modl.minecraft.api.Account;
import gg.modl.minecraft.api.IPAddress;
import gg.modl.minecraft.core.Platform;
import gg.modl.minecraft.core.PluginServices;
import gg.modl.minecraft.core.cache.Cache;
import gg.modl.minecraft.core.cache.CachedProfileRegistry;
import gg.modl.minecraft.core.integration.mojang.WebPlayer;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.support.FakePlatform;
import gg.modl.minecraft.core.support.TestAccounts;
import gg.modl.minecraft.core.support.TestPluginServices;

import org.jspecify.annotations.Nullable;

import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PlayerHeadItemBuilderTest {
    private @Nullable PluginServices services;

    @AfterEach
    void uninstallServices() {
        if (services != null) PluginServices.uninstall(services);
    }

    @Test
    void renderLoreLinesToleratesAMissingValue() {
        Map<String, String> vars = new HashMap<>();
        vars.put("location", null);

        String unknown = new LocaleManager().unknownWord().legacyText();

        List<String> rendered = LegacyLines.of(assertDoesNotThrow(() -> PlayerHeadItemBuilder.renderLoreLines(
            Collections.singletonList(ChatText.fromLegacy("&7Region: &f{location}")),
            vars,
            unknown
        )));

        assertEquals(Collections.singletonList("\u00a77Region: \u00a7f" + unknown), rendered);
    }

    @Test
    void renderLoreLinesInsertsValuesAsLiteralText() {
        Map<String, Object> vars = new HashMap<>();
        vars.put("server", "&c\u00a7lhub<red>");
        vars.put("online", PlayerHeadItemBuilder.answer(new LocaleManager(), true, true));

        List<String> rendered = LegacyLines.of(PlayerHeadItemBuilder.renderLoreLines(
            Arrays.asList(ChatText.fromLegacy("&7Server: &f{server}"), ChatText.fromLegacy("&7Online: {online}")), vars, "?"));

        assertEquals("\u00a77Server: \u00a7f&chub<red>", rendered.get(0));
        assertEquals("\u00a77Online: \u00a7a" + new LocaleManager().yesNo(true).plainText(), rendered.get(1));
    }

    @Test
    void locationJoinsTheKnownRegionAndCountryOnce() {
        assertEquals("Bavaria, Germany", PlayerHeadItemBuilder.location(address("Bavaria", "Germany"), "Unknown"));
        assertEquals("Germany", PlayerHeadItemBuilder.location(address(" ", "Germany"), "Unknown"));
        assertEquals("Singapore", PlayerHeadItemBuilder.location(address("Singapore", "Singapore"), "Unknown"));
        assertEquals("Unknown", PlayerHeadItemBuilder.location(address(null, null), "Unknown"));
    }

    private static IPAddress address(@Nullable String region, @Nullable String country) {
        return new IPAddress("203.0.113.9", country, region, null, null, Collections.emptyList(), false, false);
    }

    @Test
    void createReturnsImmediatelyWhenTextureLookupIsPending() {
        UUID targetUuid = UUID.fromString("123e4567-e89b-12d3-a456-426614174400");
        Cache cache = new Cache(new CachedProfileRegistry(MuteLedgers.unscheduled()));
        Platform platform = platform(cache);
        Account account = TestAccounts.account(targetUuid, "modltarget");
        PlayerHeadItemBuilder builder = builder(uuid -> new CompletableFuture<>());

        assertTimeoutPreemptively(
                Duration.ofMillis(200),
                () -> builder.create(platform, account, "modltarget", targetUuid));
    }

    @Test
    void createCachesAsyncTextureLookupForSubsequentRenders() throws Exception {
        UUID targetUuid = UUID.fromString("123e4567-e89b-12d3-a456-426614174401");
        Cache cache = new Cache(new CachedProfileRegistry(MuteLedgers.unscheduled()));
        Platform platform = platform(cache);
        Account account = TestAccounts.account(targetUuid, "modltarget");
        CompletableFuture<WebPlayer> textureFuture = new CompletableFuture<>();
        AtomicInteger lookupCount = new AtomicInteger();
        PlayerHeadItemBuilder builder = builder(uuid -> {
            lookupCount.incrementAndGet();
            return textureFuture;
        });

        builder.create(platform, account, "modltarget", targetUuid);

        awaitCondition(() -> lookupCount.get() == 1);
        assertEquals(1, lookupCount.get());
        assertNull(cache.getSkinTexture(targetUuid));

        textureFuture.complete(new WebPlayer("modltarget", targetUuid, "skin-id", "texture-value", true));

        awaitCondition(() -> "texture-value".equals(cache.getSkinTexture(targetUuid)));
        assertEquals("texture-value", cache.getSkinTexture(targetUuid));

        builder.create(platform, account, "modltarget", targetUuid);

        assertEquals(1, lookupCount.get());
    }

    @Test
    void firstLoginShowsTheRecordedFirstJoinAndNotTheLatestUsernameSighting() {
        UUID targetUuid = UUID.fromString("123e4567-e89b-12d3-a456-426614174403");
        Cache cache = new Cache(new CachedProfileRegistry(MuteLedgers.unscheduled()));
        cache.cacheSkinTexture(targetUuid, "texture-value");
        Platform platform = platform(cache);
        Instant today = Instant.now();
        Instant firstJoin = Instant.parse("2023-04-01T12:00:00Z");
        Account account = new Account("player-1", targetUuid,
                Collections.singletonList(new Account.Username("modltarget", today)),
                Collections.emptyList(), Collections.emptyList(), Collections.emptyList(),
                Collections.singletonMap("firstJoin", (Object) firstJoin.toString()));

        CirrusItem head = builder(uuid -> new CompletableFuture<>())
                .create(platform, account, "modltarget", targetUuid);

        StringBuilder lore = new StringBuilder();
        head.lore().forEach(line -> lore.append(line.asLegacyText()).append('\n'));
        LocaleManager locale = PluginServices.locale();
        assertTrue(lore.toString().contains(locale.formatDate(firstJoin).legacyText()));
    }

    private static PlayerHeadItemBuilder builder(Function<UUID, CompletableFuture<WebPlayer>> lookup) {
        return new PlayerHeadItemBuilder(new SkinTextureCache(lookup, System::currentTimeMillis));
    }

    private static void awaitCondition(BooleanSupplier condition) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(1);
        while (!condition.getAsBoolean() && System.nanoTime() < deadline) {
            Thread.sleep(10);
        }
    }

    private Platform platform(Cache cache) {
        services = TestPluginServices.install(cache);
        return new FakePlatform().withServerName("test");
    }
}
