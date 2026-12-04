package gg.modl.minecraft.core.impl.menus.base;

import dev.simplix.cirrus.item.CirrusItem;
import dev.simplix.cirrus.menu.DisplayedMenu;
import dev.simplix.cirrus.model.CirrusClickType;
import dev.simplix.cirrus.model.Click;
import dev.simplix.cirrus.service.MenuBuildService;
import dev.simplix.cirrus.text.CirrusChatElement;
import gg.modl.minecraft.api.Account;
import gg.modl.minecraft.api.Punishment;
import gg.modl.minecraft.api.http.request.PlayerLookupRequest;
import gg.modl.minecraft.api.http.response.PaginatedPunishmentsResponse;
import gg.modl.minecraft.api.http.response.PlayerProfileResponse;
import gg.modl.minecraft.api.http.response.PunishmentTypesResponse;
import gg.modl.minecraft.core.PluginServices;
import gg.modl.minecraft.core.cache.Cache;
import gg.modl.minecraft.core.cache.CachedProfileRegistry;
import gg.modl.minecraft.core.impl.commands.staff.ProfileMenuOpener;
import gg.modl.minecraft.core.impl.menus.inspect.HistoryMenu;
import gg.modl.minecraft.core.impl.menus.util.InspectContext;
import gg.modl.minecraft.core.impl.menus.util.MenuSlots;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.support.FakeCirrusPlayerWrapper;
import gg.modl.minecraft.core.support.FakeCommandActor;
import gg.modl.minecraft.core.support.FakeModlHttpClient;
import gg.modl.minecraft.core.support.FakePlatform;
import gg.modl.minecraft.core.support.TestPluginServices;
import gg.modl.minecraft.core.util.Permissions;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class InspectCountsTest {
    private static final UUID VIEWER = UUID.fromString("123e4567-e89b-12d3-a456-426614174601");
    private static final UUID TARGET = UUID.fromString("123e4567-e89b-12d3-a456-426614174602");
    private static final int PRELOADED = 14, PUNISHMENTS = 40, NOTES = 3;

    private final Cache cache = new Cache(new CachedProfileRegistry());
    private final PluginServices services = TestPluginServices.install(cache, new LocaleManager());
    private final FakePlatform platform = new FakePlatform();
    private final List<Integer> requestedPages = new ArrayList<>();
    private final FakeModlHttpClient client = new FakeModlHttpClient() {
        @Override
        public CompletableFuture<PunishmentTypesResponse> getPunishmentTypes() {
            return CompletableFuture.completedFuture(new PunishmentTypesResponse(Collections.emptyList(), 200));
        }

        @Override
        public CompletableFuture<PaginatedPunishmentsResponse> getPlayerPunishments(UUID uuid, int page, int limit) {
            requestedPages.add(page);
            return new CompletableFuture<>();
        }

        @Override
        public CompletableFuture<PlayerProfileResponse> lookupPlayerProfile(PlayerLookupRequest request) {
            return CompletableFuture.completedFuture(profile());
        }
    };

    @AfterEach
    void uninstall() {
        PluginServices.uninstall(services);
    }

    @Test
    void everyCommandEntryPathTakesTheCountsFromTheProfile() {
        platform.registerWrapper(VIEWER, new FakeCirrusPlayerWrapper(VIEWER));
        AtomicReference<InspectContext> opened = new AtomicReference<>();

        ProfileMenuOpener.openProfileMenu(new FakeCommandActor(VIEWER, "Staff"), client, platform, cache,
                PluginServices.locale(), "Target", (target, senderName, viewer) -> opened.set(target));

        assertNotNull(opened.get());
        assertEquals(PUNISHMENTS, opened.get().punishmentCount());
        assertEquals(NOTES, opened.get().noteCount());
    }

    @Test
    void historySpansEveryPunishmentAndFetchesThePageAfterThePreloadedOnes() {
        HistoryMenu menu = new HistoryMenu(platform, client, VIEWER, "Staff", InspectContext.of(profile()), null);

        assertEquals(6, menu.dataSource.getTotalMenuPages());
        assertFalse(menu.interceptNextPage(click()));
        assertEquals(Collections.singletonList(3), requestedPages);
    }

    @Test
    void theInspectTabsShowTheProfileCounts() {
        cache.cacheStaffPermissions(VIEWER, "Staff", "staff-1", "Helper",
                Collections.singletonList(Permissions.PUNISHMENT_VIEW));
        cache.cacheSkinTexture(TARGET, "texture");

        Map<Integer, CirrusItem> header = new InspectChrome(platform, client, VIEWER, "Staff",
                InspectContext.of(profile()), null, null).headerItems(false);

        assertTrue(lore(header.get(MenuSlots.INSPECT_HISTORY)).contains(String.valueOf(PUNISHMENTS)));
        assertTrue(lore(header.get(MenuSlots.INSPECT_NOTES)).contains(String.valueOf(NOTES)));
    }

    private static PlayerProfileResponse profile() {
        List<Punishment> newest = new ArrayList<>();
        for (int index = 0; index < PRELOADED; index++) {
            newest.add(Punishment.builder().id("PUNISH" + index).issued(Instant.ofEpochSecond(index)).build());
        }
        Account account = new Account("player-1", TARGET,
                Collections.singletonList(new Account.Username("Target", null)), Collections.emptyList(),
                Collections.emptyList(), newest, Collections.emptyList(), Collections.emptyMap());
        return new PlayerProfileResponse(account, 200, PUNISHMENTS, NOTES);
    }

    private static String lore(CirrusItem item) {
        return item.lore().stream().map(CirrusChatElement::asLegacyText).collect(Collectors.joining(" "));
    }

    private static Click click() {
        MenuBuildService closingService = (MenuBuildService) Proxy.newProxyInstance(MenuBuildService.class.getClassLoader(),
                new Class<?>[]{MenuBuildService.class}, (proxy, method, arguments) -> null);
        return new Click(CirrusClickType.LEFT_CLICK,
                new DisplayedMenu(null, null, null, closingService, 1L, new AtomicBoolean()), null, 0);
    }
}
