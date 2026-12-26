package gg.modl.minecraft.core.impl.menus.staff;

import gg.modl.minecraft.api.http.request.ActionIssuer;
import gg.modl.minecraft.api.http.response.PlayerProfileResponse;
import gg.modl.minecraft.core.connection.PanelUrl;
import gg.modl.minecraft.api.AbstractPlayer;
import gg.modl.minecraft.api.http.ApiClientException;
import gg.modl.minecraft.api.http.response.OnlinePlayersResponse;
import gg.modl.minecraft.api.http.response.RecentPunishmentsResponse;
import gg.modl.minecraft.api.http.response.ReportsResponse;
import gg.modl.minecraft.api.http.response.RolesListResponse;
import gg.modl.minecraft.api.http.response.StaffListResponse;
import gg.modl.minecraft.api.http.response.TicketsResponse;
import gg.modl.minecraft.core.Platform;
import gg.modl.minecraft.core.PluginServices;
import gg.modl.minecraft.core.cache.Cache;
import gg.modl.minecraft.core.cache.CachedProfileRegistry;
import gg.modl.minecraft.core.impl.menus.MenuScreen;
import gg.modl.minecraft.core.impl.menus.util.MenuSlots;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.mute.MuteLedgers;
import gg.modl.minecraft.core.support.FakeCirrusPlayerWrapper;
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
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StaffListMenuAsyncLoadTest {
    private static final UUID VIEWER = UUID.fromString("123e4567-e89b-12d3-a456-426614174999");
    private static final UUID REPORTED = UUID.fromString("123e4567-e89b-12d3-a456-426614174998");
    private static final int FIRST_ITEM_SLOT = 28;

    private @Nullable PluginServices services;

    @AfterEach
    void uninstallServices() {
        if (services != null) PluginServices.uninstall(services);
    }

    @Test
    void onlinePlayersDataFutureWaitsForOnlineAndReportsBeforeCompleting() {
        Cache cache = new Cache(new CachedProfileRegistry(MuteLedgers.unscheduled()));
        cache.cacheStaffPermissions(VIEWER, "Staff", "staff-1", "Admin", null,
                Collections.singletonList(Permissions.TICKET_VIEW_ALL));
        Platform platform = platform(cache);
        CompletableFuture<OnlinePlayersResponse> online = new CompletableFuture<>();
        CompletableFuture<ReportsResponse> reports = new CompletableFuture<>();

        OnlinePlayersMenu menu = new OnlinePlayersMenu(platform, new FakeModlHttpClient() {
            @Override
            public CompletableFuture<OnlinePlayersResponse> getOnlinePlayers(String cursor) {
                return online;
            }

            @Override
            protected CompletableFuture<ReportsResponse> reports() {
                return reports;
            }
        }, VIEWER, "Staff", PanelUrl.of("https://panel.example.com"), null);

        assertNotNull(menu.getDataFuture());
        assertFalse(menu.getDataFuture().isDone());

        online.complete(new OnlinePlayersResponse(Collections.emptyList(), 200, null));
        assertFalse(menu.getDataFuture().isDone());

        reports.complete(new ReportsResponse(Collections.emptyList(), 200));
        assertTrue(menu.getDataFuture().isDone());
    }

    @Test
    void anUnsuccessfulReportAnswerFailsTheLoad() {
        Cache cache = new Cache(new CachedProfileRegistry(MuteLedgers.unscheduled()));
        Platform platform = platform(cache);
        CompletableFuture<ReportsResponse> reports = new CompletableFuture<>();

        StaffReportsMenu menu = new StaffReportsMenu(platform, new FakeModlHttpClient() {
            @Override
            protected CompletableFuture<ReportsResponse> reports() {
                return reports;
            }
        }, VIEWER, "Staff", PanelUrl.of("https://panel.example.com"), null);

        assertNotNull(menu.getDataFuture());
        assertFalse(menu.getDataFuture().isDone());

        reports.complete(new ReportsResponse(Collections.emptyList(), 403));
        assertTrue(menu.getDataFuture().isCompletedExceptionally());
    }

    @Test
    void recentPunishmentsDataFutureCompletesAfterFetch() {
        Cache cache = new Cache(new CachedProfileRegistry(MuteLedgers.unscheduled()));
        Platform platform = platform(cache);
        CompletableFuture<RecentPunishmentsResponse> punishments = new CompletableFuture<>();

        RecentPunishmentsMenu menu = new RecentPunishmentsMenu(platform, new FakeModlHttpClient() {
            @Override
            public CompletableFuture<RecentPunishmentsResponse> getRecentPunishments(int hours) {
                return punishments;
            }
        }, VIEWER, "Staff", PanelUrl.of("https://panel.example.com"), null);

        assertNotNull(menu.getDataFuture());
        assertFalse(menu.getDataFuture().isDone());

        punishments.complete(new RecentPunishmentsResponse(Collections.emptyList(), 200));
        assertTrue(menu.getDataFuture().isDone());
    }

    @Test
    void ticketsDataFutureCompletesAfterFetch() {
        Cache cache = new Cache(new CachedProfileRegistry(MuteLedgers.unscheduled()));
        Platform platform = platform(cache);
        CompletableFuture<TicketsResponse> tickets = new CompletableFuture<>();

        TicketsMenu menu = new TicketsMenu(platform, new FakeModlHttpClient() {
            @Override
            protected CompletableFuture<TicketsResponse> tickets() {
                return tickets;
            }
        }, VIEWER, "Staff", PanelUrl.of("https://panel.example.com"), null);

        assertNotNull(menu.getDataFuture());
        assertFalse(menu.getDataFuture().isDone());

        tickets.complete(new TicketsResponse(Collections.emptyList(), 200));
        assertTrue(menu.getDataFuture().isDone());
    }

    @Test
    void anUnsuccessfulTicketOrPunishmentAnswerFailsTheLoad() {
        Platform platform = platform(new Cache(new CachedProfileRegistry(MuteLedgers.unscheduled())));
        FakeModlHttpClient client = new FakeModlHttpClient() {
            @Override
            protected CompletableFuture<TicketsResponse> tickets() {
                return CompletableFuture.completedFuture(new TicketsResponse(Collections.emptyList(), 500));
            }

            @Override
            public CompletableFuture<RecentPunishmentsResponse> getRecentPunishments(int hours) {
                return CompletableFuture.completedFuture(new RecentPunishmentsResponse(Collections.emptyList(), 500));
            }
        };
        PanelUrl panelUrl = PanelUrl.of("https://panel.example.com");

        assertTrue(new TicketsMenu(platform, client, VIEWER, "Staff", panelUrl, null).getDataFuture()
                .isCompletedExceptionally());
        assertTrue(new RecentPunishmentsMenu(platform, client, VIEWER, "Staff", panelUrl, null).getDataFuture()
                .isCompletedExceptionally());
    }

    @Test
    void theReportAndTicketFiltersAreSentToTheServer() {
        FakePlatform platform = reportViewerPlatform();
        ReportedPlayerClient client = new ReportedPlayerClient();
        PanelUrl panelUrl = PanelUrl.of("https://panel.example.com");

        try (MenuScreen screen = MenuScreen.of(VIEWER)) {
            new StaffReportsMenu(platform, client, VIEWER, "Staff", panelUrl, null).display(screen.viewer());
            screen.click(MenuSlots.FILTER_BUTTON);
            screen.rightClick(MenuSlots.FILTER_BUTTON);
            new TicketsMenu(platform, client, VIEWER, "Staff", panelUrl, null).display(screen.viewer());
            screen.click(MenuSlots.FILTER_BUTTON);
        }

        assertEquals(Arrays.asList(
                "reports status=open type=null limit=100",
                "reports status=open type=gameplay limit=100",
                "reports status=closed type=gameplay limit=100",
                "tickets status=open type=null limit=100",
                "tickets status=closed type=null limit=100"), client.listRequests());
    }

    @Test
    void goingBackFromAReportedPlayerKeepsTheFiltersAndTheWayBack() {
        FakePlatform platform = reportViewerPlatform();
        ReportedPlayerClient client = new ReportedPlayerClient();

        try (MenuScreen screen = MenuScreen.of(VIEWER)) {
            new StaffReportsMenu(platform, client, VIEWER, "Staff", PanelUrl.of("https://panel.example.com"), player -> { })
                    .display(screen.viewer());
            screen.click(MenuSlots.FILTER_BUTTON);
            screen.click(FIRST_ITEM_SLOT);
            screen.click(MenuSlots.COMPACT_BACK_BUTTON);

            assertEquals(Arrays.asList(
                    "reports status=open type=null limit=100",
                    "reports status=open type=gameplay limit=100",
                    "reports status=open type=gameplay limit=100"), client.listRequests());
            assertNotNull(screen.item(MenuSlots.BACK_BUTTON));
        }
    }

    @Test
    void aReportedPlayerWhoseProfileFailsIsReportedWithoutTheFailuresClassName() {
        FakePlatform platform = reportViewerPlatform();
        ReportedPlayerClient client = new ReportedPlayerClient();
        client.profile = new CompletableFuture<>();
        client.profile.completeExceptionally(new IllegalStateException("unavailable"));

        try (MenuScreen screen = MenuScreen.of(VIEWER)) {
            new StaffReportsMenu(platform, client, VIEWER, "Staff", PanelUrl.of("https://panel.example.com"), null)
                    .display(screen.viewer());
            screen.click(FIRST_ITEM_SLOT);

            assertEquals(1, screen.openedMenus());
        }
        assertEquals(PluginServices.locale().text("menus.common.action_failed").legacyText(), platform.lastMessage());
    }

    @Test
    void onlyAnOpenReportCanBeDismissed() {
        FakePlatform platform = reportViewerPlatform(Permissions.TICKET_CLOSE_ALL);
        ReportedPlayerClient client = new ReportedPlayerClient();

        try (MenuScreen screen = MenuScreen.of(VIEWER)) {
            new StaffReportsMenu(platform, client, VIEWER, "Staff", PanelUrl.of("https://panel.example.com"), null)
                    .display(screen.viewer());
            screen.rightClick(FIRST_ITEM_SLOT);
            assertEquals(Collections.singletonList("REPORT-1"), client.dismissed);

            client.status = "Closed";
            screen.rightClick(MenuSlots.FILTER_BUTTON);
            screen.rightClick(FIRST_ITEM_SLOT);

            assertEquals(Collections.singletonList("REPORT-1"), client.dismissed);
        }
    }

    @Test
    void theStaffReportItemNamesTheTypeInTheServersLanguage() {
        FakePlatform platform = reportViewerPlatform();
        LocaleManager german = new LocaleManager("de_DE");
        services = TestPluginServices.install(PluginServices.cache(), german);

        try (MenuScreen screen = MenuScreen.of(VIEWER)) {
            new StaffReportsMenu(platform, new ReportedPlayerClient(), VIEWER, "Staff",
                    PanelUrl.of("https://panel.example.com"), null).display(screen.viewer());

            String label = german.text("menus.common.report_filters.gameplay").plainText();
            assertTrue(screen.item(FIRST_ITEM_SLOT).lore().stream().anyMatch(line -> line.asLegacyText().contains(label)));
        }
    }

    @Test
    void theOnlinePlayersAskForTheOpenGameplayReports() {
        FakePlatform platform = reportViewerPlatform();
        ReportedPlayerClient client = new ReportedPlayerClient();

        new OnlinePlayersMenu(platform, client, VIEWER, "Staff", PanelUrl.of("https://panel.example.com"), null);

        assertEquals(Collections.singletonList("reports status=open type=gameplay limit=100"), client.listRequests());
    }

    private FakePlatform reportViewerPlatform(String... extraPermissions) {
        Cache cache = new Cache(new CachedProfileRegistry(MuteLedgers.unscheduled()));
        cache.cacheSkinTexture(REPORTED, "texture");
        List<String> permissions = new ArrayList<>(Arrays.asList(extraPermissions));
        permissions.add(Permissions.TICKET_VIEW_ALL);
        permissions.add(Permissions.PUNISHMENT_VIEW);
        cache.cacheStaffPermissions(VIEWER, "Staff", "staff-1", "Helper", null,
                permissions);
        services = TestPluginServices.install(cache);
        return new FakePlatform().register(new AbstractPlayer(VIEWER, "Staff", true));
    }

    private static final class ReportedPlayerClient extends FakeModlHttpClient {
        private final List<String> dismissed = new ArrayList<>();
        private String status = "Open";
        private CompletableFuture<PlayerProfileResponse> profile =
                CompletableFuture.completedFuture(TestAccounts.profileResponse(REPORTED, "Reported"));

        @Override
        protected CompletableFuture<ReportsResponse> reports() {
            return CompletableFuture.completedFuture(new ReportsResponse(Collections.singletonList(
                    new ReportsResponse.Report("REPORT-1", "gameplay", "gameplay", "Reporter", null, REPORTED.toString(),
                            "Reported", "Cheating", "Flies over the wall", status, "normal", Instant.ofEpochSecond(1_000),
                            Collections.emptyList())), 200));
        }

        @Override
        public CompletableFuture<Void> dismissReport(String reportId, String dismissedBy, String reason, ActionIssuer issuer) {
            dismissed.add(reportId);
            return CompletableFuture.completedFuture(null);
        }

        @Override
        protected CompletableFuture<TicketsResponse> tickets() {
            return CompletableFuture.completedFuture(new TicketsResponse(Collections.emptyList(), 200));
        }

        @Override
        public CompletableFuture<OnlinePlayersResponse> getOnlinePlayers(String cursor) {
            return CompletableFuture.completedFuture(new OnlinePlayersResponse(Collections.emptyList(), 200, null));
        }

        @Override
        public CompletableFuture<PlayerProfileResponse> getPlayerProfile(UUID uuid) {
            return profile;
        }
    }

    @Test
    void roleListDataFutureCompletesAfterFetchWithPermission() {
        Cache cache = new Cache(new CachedProfileRegistry(MuteLedgers.unscheduled()));
        cache.cacheStaffPermissions(VIEWER, "Staff", "staff-1", "Admin", null,
                Collections.singletonList(Permissions.STAFF_MANAGE_ROLES));
        Platform platform = platform(cache);
        CompletableFuture<RolesListResponse> roles = new CompletableFuture<>();

        RoleListMenu menu = new RoleListMenu(platform, new FakeModlHttpClient() {
            @Override
            public CompletableFuture<RolesListResponse> getRoles() {
                return roles;
            }
        }, VIEWER, "Staff", PanelUrl.of("https://panel.example.com"), null);

        assertNotNull(menu.getDataFuture());
        assertFalse(menu.getDataFuture().isDone());

        roles.complete(new RolesListResponse(Collections.emptyList(), Collections.emptyList(), 200));
        assertTrue(menu.getDataFuture().isDone());
    }

    @Test
    void roleListWithoutPermissionHasCompletedDataFuture() {
        Cache cache = new Cache(new CachedProfileRegistry(MuteLedgers.unscheduled()));
        Platform platform = platform(cache);

        RoleListMenu menu = new RoleListMenu(platform, new FakeModlHttpClient(), VIEWER, "Staff",
                PanelUrl.of("https://panel.example.com"), null);

        assertNotNull(menu.getDataFuture());
        assertTrue(menu.getDataFuture().isDone());
    }

    @Test
    void applyingARoleShowsTheRefreshedListOnTheMainThreadOnlyOnceItLoads() {
        CompletableFuture<StaffListResponse> refreshedStaff = new CompletableFuture<>();
        RoleUpdateClient client = new RoleUpdateClient(CompletableFuture.completedFuture(null), refreshedStaff);
        FakePlatform platform = staffManagerPlatform();
        StaffListMenu menu = new StaffListMenu(platform, client, VIEWER, "Staff",
                PanelUrl.of("https://panel.example.com"), null);
        int scheduledBefore = platform.mainThreadScheduleCount();

        menu.updateRole(new StaffListMenu.StaffMember("staff-2", UUID.randomUUID(), "Helper", "Helper", null),
                "Moderator", new FakeCirrusPlayerWrapper(VIEWER));

        assertEquals(Collections.singletonList("staff-2:Moderator"), client.updates);
        assertEquals(scheduledBefore, platform.mainThreadScheduleCount());

        refreshedStaff.complete(new StaffListResponse(Collections.emptyList(), 200));

        assertEquals(scheduledBefore + 1, platform.mainThreadScheduleCount());
    }

    @Test
    void aRefusedRoleUpdateReportsTheFailureAndReopensNothing() {
        CompletableFuture<Void> refused = new CompletableFuture<>();
        refused.completeExceptionally(new ApiClientException(403, "Forbidden", "PERMISSION_DENIED"));
        RoleUpdateClient client = new RoleUpdateClient(refused, new CompletableFuture<>());
        FakePlatform platform = staffManagerPlatform();
        StaffListMenu menu = new StaffListMenu(platform, client, VIEWER, "Staff",
                PanelUrl.of("https://panel.example.com"), null);

        menu.updateRole(new StaffListMenu.StaffMember("staff-2", UUID.randomUUID(), "Helper", "Helper", null),
                "Moderator", new FakeCirrusPlayerWrapper(VIEWER));
        platform.runScheduledTasks();

        assertEquals(1, client.staffLoads.get());
        assertEquals(PluginServices.locale().text("general.no_permission").legacyText(), platform.lastMessage());
    }

    private FakePlatform staffManagerPlatform(String... extraPermissions) {
        Cache cache = new Cache(new CachedProfileRegistry(MuteLedgers.unscheduled()));
        List<String> permissions = new ArrayList<>(Arrays.asList(extraPermissions));
        permissions.add(Permissions.STAFF_MANAGE_MEMBERS);
        cache.cacheStaffPermissions(VIEWER, "Staff", "staff-1", "Admin", null, permissions);
        services = TestPluginServices.install(cache);
        return new FakePlatform() {
            @Override
            public AbstractPlayer getAbstractPlayer(UUID uuid) {
                return new AbstractPlayer(uuid, "Staff", true);
            }
        }.autoRunMainThread(false);
    }

    private static final class RoleUpdateClient extends FakeModlHttpClient {
        private final CompletableFuture<Void> update;
        private final CompletableFuture<StaffListResponse> refreshedStaff;
        private final List<String> updates = new ArrayList<>();
        private final AtomicInteger staffLoads = new AtomicInteger();

        RoleUpdateClient(CompletableFuture<Void> update, CompletableFuture<StaffListResponse> refreshedStaff) {
            this.update = update;
            this.refreshedStaff = refreshedStaff;
        }

        @Override
        public CompletableFuture<RolesListResponse> getRoles() {
            return CompletableFuture.completedFuture(
                    new RolesListResponse(Collections.emptyList(), Collections.emptyList(), 200));
        }

        @Override
        public CompletableFuture<StaffListResponse> getStaffList() {
            return staffLoads.getAndIncrement() == 0
                    ? CompletableFuture.completedFuture(new StaffListResponse(Collections.emptyList(), 200))
                    : refreshedStaff;
        }

        @Override
        public CompletableFuture<Void> updateStaffRole(String staffId, String roleName, String issuerId) {
            updates.add(staffId + ":" + roleName);
            return update;
        }
    }

    @Test
    void aViewerIsOfferedOnlyRolesRankedBelowTheirOwn() {
        FakePlatform platform = staffManagerPlatform();
        StaffListMenu menu = new StaffListMenu(platform, new RankedRolesClient("Moderator"), VIEWER, "Staff",
                PanelUrl.of("https://panel.example.com"), null);

        assertEquals(Arrays.asList("Helper", "Trial"), menu.grantableRoles());
    }

    @Test
    void aViewerIsNotOfferedALowerRoleThatMayMoreThanThem() {
        FakePlatform platform = staffManagerPlatform();
        RankedRolesClient client = new RankedRolesClient("Moderator");
        client.helperPermissions = Collections.singletonList(Permissions.SETTINGS_MODIFY);
        StaffListMenu menu = new StaffListMenu(platform, client, VIEWER, "Staff",
                PanelUrl.of("https://panel.example.com"), null);

        assertEquals(Collections.singletonList("Trial"), menu.grantableRoles());
    }

    @Test
    void anAdminViewerIsOfferedEveryRoleExceptSuperAdmin() {
        FakePlatform platform = staffManagerPlatform(Permissions.ADMIN);
        StaffListMenu menu = new StaffListMenu(platform, new RankedRolesClient("Moderator"), VIEWER, "Staff",
                PanelUrl.of("https://panel.example.com"), null);

        assertEquals(Arrays.asList("Admin", "Moderator", "Helper", "Trial"), menu.grantableRoles());
    }

    private static final class RankedRolesClient extends FakeModlHttpClient {
        private final String viewerRole;
        private List<String> helperPermissions = Collections.emptyList();

        RankedRolesClient(String viewerRole) {
            this.viewerRole = viewerRole;
        }

        @Override
        public CompletableFuture<RolesListResponse> getRoles() {
            return CompletableFuture.completedFuture(new RolesListResponse(Arrays.asList(
                    role("Super Admin", 0), role("Admin", 1), role("Moderator", 2),
                    role("Helper", 3, helperPermissions), role("Trial", 4)),
                    Collections.emptyList(), 200));
        }

        @Override
        public CompletableFuture<StaffListResponse> getStaffList() {
            return CompletableFuture.completedFuture(new StaffListResponse(Collections.singletonList(
                    new StaffListResponse.StaffEntry("staff-1", "Staff", viewerRole, VIEWER.toString(), "Staff",
                            null, null, 0L, 0, null)), 200));
        }

        private static RolesListResponse.RoleEntry role(String name, int order) {
            return role(name, order, Collections.emptyList());
        }

        private static RolesListResponse.RoleEntry role(String name, int order, List<String> permissions) {
            return new RolesListResponse.RoleEntry(name.toLowerCase(Locale.ROOT).replace(' ', '-'), name, "",
                    permissions, false, order, null);
        }
    }

    private Platform platform(Cache cache) {
        services = TestPluginServices.install(cache);
        return new FakePlatform() {
            @Override
            public AbstractPlayer getAbstractPlayer(UUID uuid) {
                return new AbstractPlayer(uuid, "Staff", true);
            }
        };
    }
}
