package gg.modl.minecraft.core.impl.menus.inspect;

import dev.simplix.cirrus.item.CirrusItem;
import gg.modl.minecraft.api.AbstractPlayer;
import gg.modl.minecraft.api.http.response.PlayerProfileResponse;
import gg.modl.minecraft.api.http.response.RecentPunishmentsResponse;
import gg.modl.minecraft.api.http.response.ReportsResponse;
import gg.modl.minecraft.api.http.response.TicketsResponse;
import gg.modl.minecraft.core.PluginServices;
import gg.modl.minecraft.core.cache.Cache;
import gg.modl.minecraft.core.cache.CachedProfileRegistry;
import gg.modl.minecraft.core.connection.PanelUrl;
import gg.modl.minecraft.core.impl.menus.MenuScreen;
import gg.modl.minecraft.core.impl.menus.staff.RecentPunishmentsMenu;
import gg.modl.minecraft.core.impl.menus.staff.StaffModifyPunishmentMenu;
import gg.modl.minecraft.core.impl.menus.staff.StaffReportsMenu;
import gg.modl.minecraft.core.impl.menus.staff.TicketsMenu;
import gg.modl.minecraft.core.impl.menus.util.InspectContext;
import gg.modl.minecraft.core.impl.menus.util.InspectTabItems;
import gg.modl.minecraft.core.impl.menus.util.MenuSlots;
import gg.modl.minecraft.core.impl.menus.util.StaffTabItems;
import gg.modl.minecraft.core.impl.menus.util.StaffViewer;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.mute.MuteLedgers;
import gg.modl.minecraft.core.support.FakeCirrusPlayerWrapper;
import gg.modl.minecraft.core.support.FakeModlHttpClient;
import gg.modl.minecraft.core.support.FakePlatform;
import gg.modl.minecraft.core.support.TestAccounts;
import gg.modl.minecraft.core.support.TestPluginServices;
import gg.modl.minecraft.core.util.Permissions;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Arrays;
import java.util.Collections;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PlayerPermissionMenusTest {
    private final UUID viewer = UUID.randomUUID();
    private final InspectContext target = new InspectContext(TestAccounts.account(UUID.randomUUID(), "Target"), 0, 0);
    private final FakePlatform platform = new FakePlatform();
    private final FakeModlHttpClient client = new FakeModlHttpClient();
    private final FakeModlHttpClient pendingReports = new FakeModlHttpClient() {
        @Override
        protected CompletableFuture<ReportsResponse> reports() {
            return new CompletableFuture<>();
        }

        @Override
        protected CompletableFuture<ReportsResponse> playerReports() {
            return new CompletableFuture<>();
        }

        @Override
        protected CompletableFuture<TicketsResponse> tickets() {
            return new CompletableFuture<>();
        }
    };
    private final Cache cache = new Cache(new CachedProfileRegistry(MuteLedgers.unscheduled()));
    private final LocaleManager locale = new LocaleManager();
    private final PluginServices services = TestPluginServices.install(cache, locale);

    @AfterEach
    void uninstall() {
        PluginServices.uninstall(services);
    }

    @Test
    void staffWhoMayNotViewPlayersGetNoRecordTabs() {
        grant(Permissions.TICKET_VIEW_ALL, Permissions.PLAYER_NOTE, Permissions.PLAYER_WARN);

        Map<Integer, CirrusItem> tabs = inspectTabs();

        assertFalse(tabs.containsKey(MenuSlots.INSPECT_NOTES));
        assertFalse(tabs.containsKey(MenuSlots.INSPECT_ALTS));
        assertFalse(tabs.containsKey(MenuSlots.INSPECT_HISTORY));
        assertFalse(tabs.containsKey(MenuSlots.INSPECT_REPORTS));
        assertFalse(staffTabs().containsKey(MenuSlots.STAFF_PUNISHMENTS));
        assertTrue(staffTabs().containsKey(MenuSlots.STAFF_REPORTS));
        assertTrue(staffTabs().containsKey(MenuSlots.STAFF_TICKETS));
    }

    @Test
    void staffWithoutTicketViewingGetNoReportOrTicketTabs() {
        grant(Permissions.PUNISHMENT_VIEW);

        assertFalse(inspectTabs().containsKey(MenuSlots.INSPECT_REPORTS));
        assertFalse(staffTabs().containsKey(MenuSlots.STAFF_REPORTS));
        assertFalse(staffTabs().containsKey(MenuSlots.STAFF_TICKETS));
    }

    @Test
    void viewersWithTicketViewingGetTheReportsTab() {
        grant(Permissions.PUNISHMENT_VIEW, Permissions.TICKET_VIEW_ALL);

        assertTrue(inspectTabs().containsKey(MenuSlots.INSPECT_REPORTS));
        assertTrue(staffTabs().containsKey(MenuSlots.STAFF_REPORTS));
        assertTrue(staffTabs().containsKey(MenuSlots.STAFF_TICKETS));
    }

    @Test
    void theReportAndTicketMenusRefuseToOpenWithoutTicketViewing() {
        grant(Permissions.PUNISHMENT_VIEW);
        FakeCirrusPlayerWrapper player = new FakeCirrusPlayerWrapper(viewer);
        PanelUrl panelUrl = PanelUrl.of("https://panel.example.com");

        assertNull(new ReportsMenu(platform, pendingReports, viewer, "Staff", target, null).display(player));
        assertNull(new StaffReportsMenu(platform, pendingReports, viewer, "Staff", panelUrl, null).display(player));
        assertNull(new TicketsMenu(platform, pendingReports, viewer, "Staff", panelUrl, null).display(player));

        assertEquals(locale.text("general.no_permission").legacyText(), platform.lastMessage());
        assertEquals(3, platform.sentMessages().size());
    }

    @Test
    void theRecentPunishmentMenusRefuseToOpenWithoutPlayerViewing() {
        grant(Permissions.TICKET_VIEW_ALL);
        FakeCirrusPlayerWrapper player = new FakeCirrusPlayerWrapper(viewer);
        PanelUrl panelUrl = PanelUrl.of("https://panel.example.com");

        assertNull(new RecentPunishmentsMenu(platform, new RecentPunishmentsClient(), viewer, "Staff", panelUrl, null)
                .display(player));
        assertNull(new StaffModifyPunishmentMenu(platform, client, viewer, "Staff", target.account(),
                TestAccounts.activePunishment(2), panelUrl, back -> { }, refresh -> { }).display(player));

        assertEquals(locale.text("general.no_permission").legacyText(), platform.lastMessage());
        assertEquals(2, platform.sentMessages().size());
    }

    @Test
    void aRecentPunishmentLoadsNoProfileOnceThePermissionIsGone() {
        platform.register(new AbstractPlayer(viewer, "Staff", true));
        grant(Permissions.PUNISHMENT_VIEW);
        RecentPunishmentsClient punishments = new RecentPunishmentsClient();

        try (MenuScreen screen = MenuScreen.of(viewer)) {
            new RecentPunishmentsMenu(platform, punishments, viewer, "Staff", PanelUrl.of("https://panel.example.com"), null)
                    .display(screen.viewer());
            grant(Permissions.TICKET_VIEW_ALL);
            screen.click(28);
        }

        assertEquals(0, punishments.profileRequests);
        assertEquals(locale.text("general.no_permission").legacyText(), platform.lastMessage());
    }

    @Test
    void viewersGetEveryRecordTab() {
        grant(Permissions.PUNISHMENT_VIEW);

        Map<Integer, CirrusItem> tabs = inspectTabs();

        assertTrue(tabs.containsKey(MenuSlots.INSPECT_NOTES));
        assertTrue(tabs.containsKey(MenuSlots.INSPECT_ALTS));
        assertTrue(tabs.containsKey(MenuSlots.INSPECT_HISTORY));
        assertTrue(staffTabs().containsKey(MenuSlots.STAFF_PUNISHMENTS));
    }

    @Test
    void theInspectAndNotesMenusRefuseToOpenWithoutViewing() {
        grant(Permissions.PLAYER_NOTE);
        FakeCirrusPlayerWrapper player = new FakeCirrusPlayerWrapper(viewer);

        assertNull(new InspectMenu(platform, client, viewer, "Staff", target, null).display(player));
        assertNull(new NotesMenu(platform, client, viewer, "Staff", target, null).display(player));

        assertEquals(locale.text("general.no_permission").legacyText(), platform.lastMessage());
        assertEquals(2, platform.sentMessages().size());
    }

    @Test
    void onlyTheNotePermissionShowsTheCreateNoteButton() {
        grant(Permissions.PLAYER_WARN, Permissions.PUNISHMENT_MODIFY_NOTE);
        assertNull(notesItems().get(MenuSlots.CREATE_NOTE_BUTTON));

        grant(Permissions.PLAYER_NOTE);
        assertNotNull(notesItems().get(MenuSlots.CREATE_NOTE_BUTTON));
    }

    private final class RecentPunishmentsClient extends FakeModlHttpClient {
        private int profileRequests;

        @Override
        public CompletableFuture<RecentPunishmentsResponse> getRecentPunishments(int hours) {
            return CompletableFuture.completedFuture(new RecentPunishmentsResponse(Collections.singletonList(
                    RecentPunishmentsResponse.RecentPunishment.builder().id("P2").playerName("Target")
                            .playerUuid(target.account().getMinecraftUuid().toString()).issuerName("Staff").typeOrdinal(2)
                            .type("Ban").issued(Instant.ofEpochSecond(1_000)).build()), 200));
        }

        @Override
        public CompletableFuture<PlayerProfileResponse> getPlayerProfile(UUID uuid) {
            profileRequests++;
            return CompletableFuture.completedFuture(TestAccounts.profileResponse(uuid, "Target"));
        }
    }

    private Map<Integer, CirrusItem> notesItems() {
        return new NotesMenu(platform, client, viewer, "Staff", target, null).intercept(54);
    }

    private Map<Integer, CirrusItem> inspectTabs() {
        return InspectTabItems.create(false, "Target", 0, 0, new StaffViewer(platform, viewer)::allows);
    }

    private Map<Integer, CirrusItem> staffTabs() {
        return StaffTabItems.create(false, new StaffViewer(platform, viewer)::allows);
    }

    private void grant(String... permissions) {
        cache.cacheStaffPermissions(viewer, "Staff", "staff-1", "Helper", null, Arrays.asList(permissions));
    }
}
