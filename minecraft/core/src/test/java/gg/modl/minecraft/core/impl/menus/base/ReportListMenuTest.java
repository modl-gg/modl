package gg.modl.minecraft.core.impl.menus.base;

import gg.modl.minecraft.api.AbstractPlayer;
import gg.modl.minecraft.api.http.request.ActionIssuer;
import gg.modl.minecraft.api.http.response.ReportsResponse;
import gg.modl.minecraft.core.PluginServices;
import gg.modl.minecraft.core.cache.Cache;
import gg.modl.minecraft.core.cache.CachedProfileRegistry;
import gg.modl.minecraft.core.connection.PanelUrl;
import gg.modl.minecraft.core.impl.menus.MenuScreen;
import gg.modl.minecraft.core.impl.menus.inspect.ReportsMenu;
import gg.modl.minecraft.core.impl.menus.staff.StaffReportsMenu;
import gg.modl.minecraft.core.impl.menus.util.InspectContext;
import gg.modl.minecraft.core.impl.menus.util.MenuSlots;
import gg.modl.minecraft.core.mute.MuteLedgers;
import gg.modl.minecraft.core.support.FakeModlHttpClient;
import gg.modl.minecraft.core.support.FakePlatform;
import gg.modl.minecraft.core.support.TestAccounts;
import gg.modl.minecraft.core.support.TestPluginServices;
import gg.modl.minecraft.core.util.Permissions;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ReportListMenuTest {
    private static final UUID VIEWER = UUID.fromString("123e4567-e89b-12d3-a456-426614174711");
    private static final UUID REPORTED = UUID.fromString("123e4567-e89b-12d3-a456-426614174712");
    private static final int FIRST_ITEM_SLOT = 28, DATED_REPORTS = 9;

    private final Cache cache = new Cache(new CachedProfileRegistry(MuteLedgers.unscheduled()));
    private final PluginServices services = TestPluginServices.install(cache);
    private final FakePlatform platform = new FakePlatform().register(new AbstractPlayer(VIEWER, "Staff", true));
    private final ReportsClient client = new ReportsClient();

    ReportListMenuTest() {
        cache.cacheSkinTexture(REPORTED, "texture");
        cache.cacheStaffPermissions(VIEWER, "Staff", "staff-1", "Helper", null,
                Arrays.asList(Permissions.TICKET_VIEW_ALL, Permissions.TICKET_CLOSE_ALL, Permissions.PUNISHMENT_VIEW));
    }

    @AfterEach
    void uninstall() {
        PluginServices.uninstall(services);
    }

    @Test
    void dismissingAReportOfTheStaffListReopensTheSamePageWithTheSameFilters() {
        dismissOnTheSecondPage(new StaffReportsMenu(platform, client, VIEWER, "Staff",
                PanelUrl.of("https://panel.example.com"), null));

        assertEquals(Arrays.asList(
                "reports status=open type=null limit=100",
                "reports status=open type=gameplay limit=100",
                "reports status=open type=gameplay limit=100"), client.listRequests());
    }

    @Test
    void dismissingAReportOfAnInspectedPlayerReopensTheSamePageWithTheSameFilters() {
        dismissOnTheSecondPage(new ReportsMenu(platform, client, VIEWER, "Staff",
                new InspectContext(TestAccounts.account(REPORTED, "Reported"), 0, 0), null));

        assertEquals(Arrays.asList(
                "player reports status=open type=null limit=100",
                "player reports status=open type=gameplay limit=100",
                "player reports status=open type=gameplay limit=100"), client.listRequests());
    }

    private void dismissOnTheSecondPage(ReportListMenu menu) {
        try (MenuScreen screen = MenuScreen.of(VIEWER)) {
            menu.display(screen.viewer());
            screen.click(MenuSlots.FILTER_BUTTON);
            screen.click(MenuSlots.PAGE_NEXT);
            screen.rightClick(FIRST_ITEM_SLOT);

            assertEquals(Collections.singletonList("REPORT-2"), client.dismissed);
            assertTrue(screen.title().endsWith("(2/2)"), screen.title());
            assertShows(screen, FIRST_ITEM_SLOT, "REPORT-2");
            assertShows(screen, FIRST_ITEM_SLOT + 1, "REPORT-1");
            assertShows(screen, FIRST_ITEM_SLOT + 2, "UNDATED");
        }
    }

    private static void assertShows(MenuScreen screen, int slot, String reportId) {
        String title = screen.item(slot).displayName().asLegacyText();
        assertTrue(title.contains(reportId), title);
    }

    private static final class ReportsClient extends FakeModlHttpClient {
        private final List<String> dismissed = new ArrayList<>();

        @Override
        protected CompletableFuture<ReportsResponse> reports() {
            List<ReportsResponse.Report> reports = new ArrayList<>();
            reports.add(report("UNDATED", null));
            for (int number = 1; number <= DATED_REPORTS; number++)
                reports.add(report("REPORT-" + number, Instant.ofEpochSecond(number)));
            return CompletableFuture.completedFuture(new ReportsResponse(reports, 200));
        }

        @Override
        protected CompletableFuture<ReportsResponse> playerReports() {
            return reports();
        }

        @Override
        public CompletableFuture<Void> dismissReport(String reportId, String dismissedBy, String reason, ActionIssuer issuer) {
            dismissed.add(reportId);
            return CompletableFuture.completedFuture(null);
        }

        private static ReportsResponse.Report report(String id, @Nullable Instant createdAt) {
            return new ReportsResponse.Report(id, "gameplay", "gameplay", "Reporter", null, REPORTED.toString(), "Reported",
                    "Cheating", "Flies over the wall", "Open", "normal", createdAt, Collections.emptyList());
        }
    }
}
