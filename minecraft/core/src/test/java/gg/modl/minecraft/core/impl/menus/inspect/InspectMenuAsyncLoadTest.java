package gg.modl.minecraft.core.impl.menus.inspect;

import gg.modl.minecraft.api.AbstractPlayer;
import gg.modl.minecraft.api.http.response.ReportsResponse;
import gg.modl.minecraft.core.Platform;
import gg.modl.minecraft.core.cache.Cache;
import gg.modl.minecraft.core.cache.CachedProfileRegistry;
import gg.modl.minecraft.core.impl.menus.MenuScreen;
import gg.modl.minecraft.core.impl.menus.util.InspectContext;
import gg.modl.minecraft.core.impl.menus.util.MenuSlots;
import gg.modl.minecraft.core.mute.MuteLedgers;
import gg.modl.minecraft.core.support.FakeModlHttpClient;
import gg.modl.minecraft.core.support.FakePlatform;
import gg.modl.minecraft.core.support.TestAccounts;
import gg.modl.minecraft.core.support.TestPluginServices;
import gg.modl.minecraft.core.util.Permissions;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class InspectMenuAsyncLoadTest {
    private static final UUID VIEWER = UUID.fromString("123e4567-e89b-12d3-a456-426614174111");
    private static final UUID TARGET = UUID.fromString("123e4567-e89b-12d3-a456-426614174222");

    @Test
    void reportsMenuDataFutureWaitsForFetch() {
        Cache cache = new Cache(new CachedProfileRegistry(MuteLedgers.unscheduled()));
        Platform platform = platform(cache);
        CompletableFuture<ReportsResponse> reports = new CompletableFuture<>();

        ReportsMenu menu = new ReportsMenu(platform, httpClient(reports), VIEWER, "Staff", target(TARGET), null);

        assertNotNull(menu.getDataFuture());
        assertFalse(menu.getDataFuture().isDone());

        reports.complete(new ReportsResponse(Collections.emptyList(), 200));
        assertTrue(menu.getDataFuture().isDone());
        assertFalse(menu.getDataFuture().isCompletedExceptionally());
    }

    @Test
    void anUnsuccessfulReportAnswerFailsTheLoad() {
        Cache cache = new Cache(new CachedProfileRegistry(MuteLedgers.unscheduled()));
        Platform platform = platform(cache);
        CompletableFuture<ReportsResponse> reports = new CompletableFuture<>();

        ReportsMenu menu = new ReportsMenu(platform, httpClient(reports), VIEWER, "Staff", target(TARGET), null);

        assertFalse(menu.getDataFuture().isDone());

        reports.complete(new ReportsResponse(Collections.emptyList(), 403));
        assertTrue(menu.getDataFuture().isCompletedExceptionally());
    }

    @Test
    void theFiltersAreSentToTheServer() {
        Cache cache = new Cache(new CachedProfileRegistry(MuteLedgers.unscheduled()));
        cache.cacheSkinTexture(TARGET, "texture");
        cache.cacheStaffPermissions(VIEWER, "Staff", "staff-1", "Helper", null,
                Arrays.asList(Permissions.PUNISHMENT_VIEW, Permissions.TICKET_VIEW_ALL));
        Platform platform = platform(cache);
        FakeModlHttpClient client = httpClient(
                CompletableFuture.completedFuture(new ReportsResponse(Collections.emptyList(), 200)));

        try (MenuScreen screen = MenuScreen.of(VIEWER)) {
            new ReportsMenu(platform, client, VIEWER, "Staff", target(TARGET), null).display(screen.viewer());
            screen.click(MenuSlots.FILTER_BUTTON);
            screen.rightClick(MenuSlots.FILTER_BUTTON);
        }

        assertEquals(Arrays.asList(
                "player reports status=open type=null limit=100",
                "player reports status=open type=gameplay limit=100",
                "player reports status=closed type=gameplay limit=100"), client.listRequests());
    }

    private static InspectContext target(UUID uuid) {
        return new InspectContext(TestAccounts.account(uuid, "modltarget"), 0, 0);
    }

    private static FakeModlHttpClient httpClient(CompletableFuture<ReportsResponse> playerReports) {
        return new FakeModlHttpClient() {
            @Override
            protected CompletableFuture<ReportsResponse> playerReports() {
                return playerReports;
            }
        };
    }

    private static Platform platform(Cache cache) {
        TestPluginServices.install(cache);
        return new FakePlatform().register(new AbstractPlayer(VIEWER, "Staff", true));
    }
}
