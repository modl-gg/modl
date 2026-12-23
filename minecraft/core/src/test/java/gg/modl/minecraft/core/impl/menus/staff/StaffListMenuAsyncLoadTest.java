package gg.modl.minecraft.core.impl.menus.staff;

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
import gg.modl.minecraft.core.mute.MuteLedgers;
import gg.modl.minecraft.core.support.FakeCirrusPlayerWrapper;
import gg.modl.minecraft.core.support.FakeModlHttpClient;
import gg.modl.minecraft.core.support.FakePlatform;
import gg.modl.minecraft.core.support.TestPluginServices;
import gg.modl.minecraft.core.util.Permissions;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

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
            public CompletableFuture<ReportsResponse> getReports(String status) {
                return reports;
            }
        }, VIEWER, "Staff", true, PanelUrl.of("https://panel.example.com"), null);

        assertNotNull(menu.getDataFuture());
        assertFalse(menu.getDataFuture().isDone());

        online.complete(new OnlinePlayersResponse(Collections.emptyList(), 200, null));
        assertFalse(menu.getDataFuture().isDone());

        reports.complete(new ReportsResponse(Collections.emptyList(), 200));
        assertTrue(menu.getDataFuture().isDone());
    }

    @Test
    void staffReportsDataFutureCompletesNormallyEvenOnUnsuccessfulResponse() {
        Cache cache = new Cache(new CachedProfileRegistry(MuteLedgers.unscheduled()));
        Platform platform = platform(cache);
        CompletableFuture<ReportsResponse> reports = new CompletableFuture<>();

        StaffReportsMenu menu = new StaffReportsMenu(platform, new FakeModlHttpClient() {
            @Override
            public CompletableFuture<ReportsResponse> getReports(String status) {
                return reports;
            }
        }, VIEWER, "Staff", true, PanelUrl.of("https://panel.example.com"), null);

        assertNotNull(menu.getDataFuture());
        assertFalse(menu.getDataFuture().isDone());

        reports.complete(new ReportsResponse(Collections.emptyList(), 403));
        assertTrue(menu.getDataFuture().isDone());
        assertFalse(menu.getDataFuture().isCompletedExceptionally());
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
        }, VIEWER, "Staff", true, PanelUrl.of("https://panel.example.com"), null);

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
            public CompletableFuture<TicketsResponse> getTickets(String status, String type) {
                return tickets;
            }
        }, VIEWER, "Staff", true, PanelUrl.of("https://panel.example.com"), null);

        assertNotNull(menu.getDataFuture());
        assertFalse(menu.getDataFuture().isDone());

        tickets.complete(new TicketsResponse(Collections.emptyList(), 200));
        assertTrue(menu.getDataFuture().isDone());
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
        }, VIEWER, "Staff", true, PanelUrl.of("https://panel.example.com"), null);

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
                false, PanelUrl.of("https://panel.example.com"), null);

        assertNotNull(menu.getDataFuture());
        assertTrue(menu.getDataFuture().isDone());
    }

    @Test
    void applyingARoleShowsTheRefreshedListOnTheMainThreadOnlyOnceItLoads() {
        CompletableFuture<StaffListResponse> refreshedStaff = new CompletableFuture<>();
        RoleUpdateClient client = new RoleUpdateClient(CompletableFuture.completedFuture(null), refreshedStaff);
        FakePlatform platform = staffManagerPlatform();
        StaffListMenu menu = new StaffListMenu(platform, client, VIEWER, "Staff", true,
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
        StaffListMenu menu = new StaffListMenu(platform, client, VIEWER, "Staff", true,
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
        StaffListMenu menu = new StaffListMenu(platform, new RankedRolesClient("Moderator"), VIEWER, "Staff", true,
                PanelUrl.of("https://panel.example.com"), null);

        assertEquals(Arrays.asList("Helper", "Trial"), menu.grantableRoles());
    }

    @Test
    void anAdminViewerIsOfferedEveryRoleExceptSuperAdmin() {
        FakePlatform platform = staffManagerPlatform(Permissions.ADMIN);
        StaffListMenu menu = new StaffListMenu(platform, new RankedRolesClient("Moderator"), VIEWER, "Staff", true,
                PanelUrl.of("https://panel.example.com"), null);

        assertEquals(Arrays.asList("Admin", "Moderator", "Helper", "Trial"), menu.grantableRoles());
    }

    private static final class RankedRolesClient extends FakeModlHttpClient {
        private final String viewerRole;

        RankedRolesClient(String viewerRole) {
            this.viewerRole = viewerRole;
        }

        @Override
        public CompletableFuture<RolesListResponse> getRoles() {
            return CompletableFuture.completedFuture(new RolesListResponse(Arrays.asList(
                    role("Super Admin", 0), role("Admin", 1), role("Moderator", 2), role("Helper", 3), role("Trial", 4)),
                    Collections.emptyList(), 200));
        }

        @Override
        public CompletableFuture<StaffListResponse> getStaffList() {
            return CompletableFuture.completedFuture(new StaffListResponse(Collections.singletonList(
                    new StaffListResponse.StaffEntry("staff-1", "Staff", viewerRole, VIEWER.toString(), "Staff",
                            null, null, 0L, 0, null)), 200));
        }

        private static RolesListResponse.RoleEntry role(String name, int order) {
            return new RolesListResponse.RoleEntry(name.toLowerCase(Locale.ROOT).replace(' ', '-'), name, "",
                    Collections.emptyList(), false, order, null);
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
