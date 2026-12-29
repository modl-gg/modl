package gg.modl.minecraft.core.menu.punishment;

import dev.simplix.cirrus.item.CirrusItemType;
import gg.modl.minecraft.api.AbstractPlayer;
import gg.modl.minecraft.api.Account;
import gg.modl.minecraft.api.http.response.ReportsResponse;
import gg.modl.minecraft.core.PluginServices;
import gg.modl.minecraft.core.cache.Cache;
import gg.modl.minecraft.core.cache.CachedProfileRegistry;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.menu.base.InspectChrome;
import gg.modl.minecraft.core.menu.base.MenuScreen;
import gg.modl.minecraft.core.menu.inspect.InspectContext;
import gg.modl.minecraft.core.menu.item.MenuSlots;
import gg.modl.minecraft.core.mute.MuteLedgers;
import gg.modl.minecraft.core.staff.Permissions;
import gg.modl.minecraft.core.support.FakeModlHttpClient;
import gg.modl.minecraft.core.support.FakePlatform;
import gg.modl.minecraft.core.support.TestAccounts;
import gg.modl.minecraft.core.support.TestPluginServices;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LinkReportsMenuTest {
    private static final UUID VIEWER = UUID.fromString("123e4567-e89b-12d3-a456-426614174801");
    private static final UUID TARGET = UUID.fromString("123e4567-e89b-12d3-a456-426614174802");
    private static final int REPORTS = 9, SECOND_ITEM_SLOT = 29;

    private final Cache cache = new Cache(new CachedProfileRegistry(MuteLedgers.unscheduled()));
    private final PluginServices services = TestPluginServices.install(cache, new LocaleManager());
    private final FakePlatform platform = new FakePlatform().register(new AbstractPlayer(VIEWER, "Staff", true));
    private final MenuScreen screen = MenuScreen.of(VIEWER);
    private final AtomicReference<Set<String>> applied = new AtomicReference<>();
    private final FakeModlHttpClient client = new FakeModlHttpClient() {
        @Override
        protected CompletableFuture<ReportsResponse> playerReports() {
            List<ReportsResponse.Report> reports = new ArrayList<>();
            for (int index = 0; index < REPORTS; index++) reports.add(report("REPORT-" + index));
            return CompletableFuture.completedFuture(new ReportsResponse(reports, 200));
        }
    };

    @BeforeEach
    void openTheSecondPage() {
        cache.cacheSkinTexture(TARGET, "texture");
        cache.cacheStaffPermissions(VIEWER, "Staff", "staff-1", "Helper", null,
                Collections.singletonList(Permissions.TICKET_VIEW_ALL));
        Account target = TestAccounts.account(TARGET, "Target");
        new LinkReportsMenu(platform, client, VIEWER, "Staff",
                new InspectChrome(platform, client, VIEWER, "Staff", new InspectContext(target, 0, 0), null, null),
                target, Collections.emptySet(), null, applied::set).display(screen.viewer());
        screen.click(MenuSlots.PAGE_NEXT);
        assertPage(2);
    }

    @AfterEach
    void uninstall() {
        screen.close();
        PluginServices.uninstall(services);
    }

    @Test
    void selectingAReportOnTheSecondPageStaysThere() {
        screen.click(SECOND_ITEM_SLOT);

        assertPage(2);
        assertEquals(CirrusItemType.LIME_DYE, screen.item(SECOND_ITEM_SLOT).itemType());

        screen.click(MenuSlots.LINK_REPORTS_APPLY);

        assertEquals(Collections.singleton("REPORT-8"), applied.get());
    }

    @Test
    void selectingEveryReportStaysOnTheSecondPage() {
        screen.click(MenuSlots.LINK_REPORTS_SELECT_ALL);

        assertPage(2);
        screen.click(MenuSlots.LINK_REPORTS_APPLY);
        assertEquals(REPORTS, applied.get().size());
    }

    @Test
    void anotherFilterStartsOnTheFirstPage() {
        screen.click(MenuSlots.LINK_REPORTS_FILTER);

        assertPage(1);
    }

    private void assertPage(int page) {
        assertTrue(screen.title().endsWith("(" + page + "/2)"), screen.title());
    }

    private static ReportsResponse.Report report(String id) {
        return new ReportsResponse.Report(id, "gameplay", "gameplay", "Reporter", null, TARGET.toString(), "Target",
                "Cheating", "Flies over the wall", "Open", "normal", Instant.ofEpochSecond(1_000), Collections.emptyList());
    }
}
