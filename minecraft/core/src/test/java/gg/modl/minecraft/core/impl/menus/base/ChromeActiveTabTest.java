package gg.modl.minecraft.core.impl.menus.base;

import gg.modl.minecraft.api.Account;
import gg.modl.minecraft.api.http.response.PaginatedPunishmentsResponse;
import gg.modl.minecraft.api.http.response.PunishmentTypesResponse;
import gg.modl.minecraft.core.PluginServices;
import gg.modl.minecraft.core.cache.Cache;
import gg.modl.minecraft.core.cache.CachedProfileRegistry;
import gg.modl.minecraft.core.connection.PanelUrl;
import gg.modl.minecraft.core.impl.menus.inspect.HistoryMenu;
import gg.modl.minecraft.core.impl.menus.util.InspectContext;
import gg.modl.minecraft.core.impl.menus.util.InspectTabItems.InspectTab;
import gg.modl.minecraft.core.impl.menus.util.StaffTabItems.StaffTab;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.mute.MuteLedgers;
import gg.modl.minecraft.core.support.FakeModlHttpClient;
import gg.modl.minecraft.core.support.FakePlatform;
import gg.modl.minecraft.core.support.TestPluginServices;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChromeActiveTabTest {
    private static final UUID VIEWER = UUID.fromString("123e4567-e89b-12d3-a456-426614174611");
    private static final UUID TARGET = UUID.fromString("123e4567-e89b-12d3-a456-426614174612");

    private final PluginServices services = TestPluginServices.install(new Cache(new CachedProfileRegistry(MuteLedgers.unscheduled())), new LocaleManager());
    private final FakePlatform platform = new FakePlatform();
    private final FakeModlHttpClient client = new FakeModlHttpClient() {
        @Override
        public CompletableFuture<PunishmentTypesResponse> getPunishmentTypes() {
            return CompletableFuture.completedFuture(new PunishmentTypesResponse(Collections.emptyList(), 200));
        }

        @Override
        public CompletableFuture<PaginatedPunishmentsResponse> getPlayerPunishments(UUID uuid, int page, int limit) {
            return CompletableFuture.completedFuture(
                    new PaginatedPunishmentsResponse(Collections.emptyList(), 0, 1, false, 200));
        }
    };

    @AfterEach
    void uninstall() {
        PluginServices.uninstall(services);
    }

    @Test
    void theHistoryTabDoesNothingInsideHistoryWhileTheOtherTabsStillNavigate() {
        HistoryMenu history = new HistoryMenu(platform, client, VIEWER, "Staff", new InspectContext(target(), 0, 0), null);

        List<String> registered = navigationOf(history.chrome);

        assertFalse(registered.contains(InspectTab.HISTORY.getAction()));
        assertTrue(registered.contains(InspectTab.NOTES.getAction()));
        assertTrue(registered.contains(InspectTab.PUNISH.getAction()));
    }

    @Test
    void anInspectChromeWithoutAnActiveTabNavigatesToEveryTab() {
        List<String> registered = navigationOf(
                new InspectChrome(platform, client, VIEWER, "Staff", new InspectContext(target(), 0, 0), null, null));

        for (InspectTab tab : InspectTab.values()) assertTrue(registered.contains(tab.getAction()));
    }

    @Test
    void theStaffChromeSkipsOnlyItsActiveTab() {
        List<String> registered = navigationOf(new StaffChrome(platform, client, VIEWER, "Staff",
                PanelUrl.of("https://panel.example.com"), StaffTab.SETTINGS));

        assertFalse(registered.contains(StaffTab.SETTINGS.getAction()));
        assertTrue(registered.contains(StaffTab.ONLINE_PLAYERS.getAction()));
        assertTrue(registered.contains(StaffTab.PANEL.getAction()));
    }

    private static List<String> navigationOf(MenuChrome chrome) {
        List<String> registered = new ArrayList<>();
        chrome.registerNavigation((name, handler) -> registered.add(name));
        return registered;
    }

    private static Account target() {
        return new Account("player-1", TARGET,
                Collections.singletonList(new Account.Username("Target", null)), Collections.emptyList(),
                Collections.emptyList(), Collections.emptyList(), Collections.emptyMap());
    }
}
