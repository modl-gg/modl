package gg.modl.minecraft.core.impl.menus.util;

import gg.modl.minecraft.api.Account;
import gg.modl.minecraft.api.IPAddress;
import gg.modl.minecraft.core.PluginServices;
import gg.modl.minecraft.core.cache.Cache;
import gg.modl.minecraft.core.cache.CachedProfileRegistry;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.mute.MuteLedgers;
import gg.modl.minecraft.core.support.TestPluginServices;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class PresenceTest {
    private static final Instant TODAY = Instant.parse("2026-12-03T10:00:00Z");
    private static final Instant FIRST_JOIN = Instant.parse("2023-04-01T12:00:00Z");
    private static final Instant EARLIEST_ADDRESS = Instant.parse("2024-02-10T08:00:00Z");

    private final LocaleManager locale = new LocaleManager();
    private PluginServices services;

    @BeforeEach
    void install() {
        services = TestPluginServices.install(new Cache(new CachedProfileRegistry(MuteLedgers.unscheduled())), locale);
    }

    @AfterEach
    void uninstall() {
        PluginServices.uninstall(services);
    }

    @Test
    void theRecordedFirstJoinWinsOverARecentUsernameSighting() {
        Account account = account(Collections.singletonMap("firstJoin", (Object) FIRST_JOIN.toString()),
                Collections.singletonList(address(EARLIEST_ADDRESS)));

        assertEquals(FIRST_JOIN, Presence.firstJoin(account));
        assertEquals(locale.formatDate(FIRST_JOIN).legacyText(), Presence.firstJoinText(locale, account).legacyText());
    }

    @Test
    void aFirstJoinSentAsEpochMillisIsRead() {
        Account account = account(Collections.singletonMap("firstJoin", (Object) (double) FIRST_JOIN.toEpochMilli()),
                Collections.<IPAddress>emptyList());

        assertEquals(FIRST_JOIN, Presence.firstJoin(account));
    }

    @Test
    void withoutARecordedFirstJoinTheEarliestAddressFirstLoginIsUsed() {
        Account account = account(Collections.<String, Object>emptyMap(),
                Arrays.asList(address(TODAY), address(EARLIEST_ADDRESS), address(null)));

        assertEquals(EARLIEST_ADDRESS, Presence.firstJoin(account));
    }

    @Test
    void anUnreadableFirstJoinFallsBackToTheAddresses() {
        Account account = account(Collections.singletonMap("firstJoin", (Object) "not a date"),
                Collections.singletonList(address(EARLIEST_ADDRESS)));

        assertEquals(EARLIEST_ADDRESS, Presence.firstJoin(account));
    }

    @Test
    void withNeitherTheUnknownWordIsShown() {
        Account account = account(Collections.<String, Object>emptyMap(), Collections.<IPAddress>emptyList());

        assertNull(Presence.firstJoin(account));
        assertEquals(locale.unknownWord(), Presence.firstJoinText(locale, account));
    }

    private static Account account(Map<String, Object> data, List<IPAddress> addresses) {
        return new Account(
                "player-1",
                UUID.fromString("123e4567-e89b-12d3-a456-426614174500"),
                Collections.singletonList(new Account.Username("modltarget", TODAY)),
                Collections.emptyList(),
                addresses,
                Collections.emptyList(),
                data
        );
    }

    private static IPAddress address(@Nullable Instant firstLogin) {
        return new IPAddress("203.0.113.9", null, null, null, firstLogin, Collections.<Instant>emptyList(), false, false);
    }
}
