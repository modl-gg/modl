package gg.modl.minecraft.core.impl.commands.staff;

import gg.modl.minecraft.api.http.request.PlayerLookupRequest;
import gg.modl.minecraft.api.http.response.PlayerLookupResponse;
import gg.modl.minecraft.core.TestHttpClients;
import gg.modl.minecraft.core.boot.CoreState;
import gg.modl.minecraft.core.cache.Cache;
import gg.modl.minecraft.core.cache.CachedProfileRegistry;
import gg.modl.minecraft.core.connection.PanelUrl;
import gg.modl.minecraft.core.staff.action.StaffActionGate;
import gg.modl.minecraft.core.support.FakeCommandActor;
import gg.modl.minecraft.core.support.FakeModlHttpClient;
import gg.modl.minecraft.core.support.FakePlatform;
import gg.modl.minecraft.core.support.MapLocaleManager;
import gg.modl.minecraft.core.util.Permissions;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ReportsCommandTest {
    private final UUID staff = UUID.randomUUID();
    private final Cache cache = new Cache(new CachedProfileRegistry());
    private final MapLocaleManager locale = new MapLocaleManager().withFallback(path -> path);
    private final AtomicInteger lookups = new AtomicInteger();
    private final FakeModlHttpClient client = new FakeModlHttpClient() {
        @Override
        public CompletableFuture<PlayerLookupResponse> lookupPlayer(PlayerLookupRequest request) {
            lookups.incrementAndGet();
            return new CompletableFuture<>();
        }
    };
    private final ReportsCommand command = new ReportsCommand(TestHttpClients.connected(client), new FakePlatform(),
            cache, locale, PanelUrl.of("https://panel.example.com"),
            new StaffActionGate(() -> CoreState.RUNNING, cache, locale, null, actor -> false));

    @Test
    void printingAPlayersReportsNeedsTicketViewing() {
        grant(Permissions.PUNISHMENT_VIEW);
        FakeCommandActor actor = new FakeCommandActor(staff, "Staff");

        command.reports(actor, "Target", "-p");

        assertEquals(0, lookups.get());
        assertEquals("general.no_permission", actor.lastMessage());
    }

    @Test
    void printingAPlayersReportsNeedsPlayerViewing() {
        grant(Permissions.TICKET_VIEW_ALL);
        FakeCommandActor actor = new FakeCommandActor(staff, "Staff");

        command.reports(actor, "Target", "-p");

        assertEquals(0, lookups.get());
        assertEquals("general.no_permission", actor.lastMessage());
    }

    @Test
    void staffWhoViewPlayersAndTicketsMayPrintAPlayersReports() {
        grant(Permissions.PUNISHMENT_VIEW, Permissions.TICKET_VIEW_ALL);

        command.reports(new FakeCommandActor(staff, "Staff"), "Target", "-p");

        assertEquals(1, lookups.get());
    }

    private void grant(String... permissions) {
        cache.cacheStaffPermissions(staff, "Staff", "staff-1", "Helper", Arrays.asList(permissions));
    }
}
