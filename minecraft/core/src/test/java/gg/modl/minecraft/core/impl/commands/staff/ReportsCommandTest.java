package gg.modl.minecraft.core.impl.commands.staff;

import gg.modl.minecraft.core.command.CommandOriginPolicy;
import gg.modl.minecraft.core.command.CommandSourceSettings;
import gg.modl.minecraft.api.http.ApiClientException;
import gg.modl.minecraft.api.http.ReportApi;
import gg.modl.minecraft.api.http.request.PlayerLookupRequest;
import gg.modl.minecraft.api.http.response.PlayerLookupResponse;
import gg.modl.minecraft.api.http.response.ReportsResponse;
import gg.modl.minecraft.core.TestHttpClients;
import gg.modl.minecraft.core.boot.CoreState;
import gg.modl.minecraft.core.cache.Cache;
import gg.modl.minecraft.core.cache.CachedProfileRegistry;
import gg.modl.minecraft.core.connection.PanelUrl;
import gg.modl.minecraft.core.mute.MuteLedgers;
import gg.modl.minecraft.core.staff.action.StaffActionGate;
import gg.modl.minecraft.core.support.FakeCommandActor;
import gg.modl.minecraft.core.support.FakeModlHttpClient;
import gg.modl.minecraft.core.support.FakePlatform;
import gg.modl.minecraft.core.support.MapLocaleManager;
import gg.modl.minecraft.core.util.Java8Collections;
import gg.modl.minecraft.core.util.Permissions;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ReportsCommandTest {
    private final UUID staff = UUID.randomUUID();
    private final Cache cache = new Cache(new CachedProfileRegistry(MuteLedgers.unscheduled()));
    private final MapLocaleManager locale = new MapLocaleManager().withFallback(path -> path)
            .put("print.reports.open_entry", "{id} {player} {reporter}")
            .put("print.reports.entry_content", "{content}")
            .put("print.reports.total", "{page}/{total_pages}")
            .put("print.reports.total_truncated", "{page}/{total_pages}, {count} most recent")
            .put("print.reports.error", "Reports failed: {error}");
    private final AtomicInteger lookups = new AtomicInteger();
    private final List<String> reportStatuses = new ArrayList<>();
    private final List<ReportsResponse.Report> openReports = new ArrayList<>();
    private Supplier<CompletableFuture<ReportsResponse>> reportsAnswer =
            () -> CompletableFuture.completedFuture(new ReportsResponse(openReports, 200));
    private final FakeModlHttpClient client = new FakeModlHttpClient() {
        @Override
        public CompletableFuture<PlayerLookupResponse> lookupPlayer(PlayerLookupRequest request) {
            lookups.incrementAndGet();
            return CompletableFuture.completedFuture(new PlayerLookupResponse(null, new PlayerLookupResponse.PlayerData(
                    UUID.randomUUID().toString(), "Target", null, null, null, null, false), 200));
        }

        @Override
        public CompletableFuture<ReportsResponse> getReports(String status, @Nullable String type, int limit) {
            assertEquals(ReportApi.MAX_REPORTS, limit);
            reportStatuses.add(status);
            return reportsAnswer.get();
        }

        @Override
        public CompletableFuture<ReportsResponse> getPlayerReports(UUID playerUuid, String status, @Nullable String type, int limit) {
            assertEquals(ReportApi.MAX_REPORTS, limit);
            return reportsAnswer.get();
        }
    };
    private final ReportsCommand command = commandOn(new FakePlatform());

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

    @Test
    void printingWithoutAPlayerListsTheOpenReportsNewestFirst() {
        grant(Permissions.TICKET_VIEW_ALL);
        openReports.add(report("older", "Alpha", Instant.parse("2026-06-01T10:00:00Z"), "&4spoofed"));
        openReports.add(report("newer", "Bravo", Instant.parse("2026-06-02T10:00:00Z"), null));
        FakeCommandActor actor = new FakeCommandActor(staff, "Staff");

        command.reports(actor, "-p", null);

        assertEquals(Collections.singletonList("open"), reportStatuses);
        assertEquals(Arrays.asList("print.reports.open_header", "newer Bravo Reporter", "older Alpha Reporter",
                "&4spoofed", "1/1", "print.reports.footer"), actor.messages());
    }

    @Test
    void aReportWithoutASubjectShowsTheFirstLineOfItsContent() {
        grant(Permissions.TICKET_VIEW_ALL);
        openReports.add(report("content", "Alpha", Instant.parse("2026-06-02T10:00:00Z"), "", "**Fly** near spawn\n\nmore"));
        openReports.add(report("subject", "Bravo", Instant.parse("2026-06-01T10:00:00Z"), "Reach", "Hits from far away"));
        openReports.add(report("neither", "Carol", Instant.parse("2026-05-31T10:00:00Z"), "", ""));
        FakeCommandActor actor = new FakeCommandActor(staff, "Staff");

        command.reports(actor, "-p", null);

        assertEquals(Arrays.asList("print.reports.open_header", "content Alpha Reporter", "Fly near spawn",
                "subject Bravo Reporter", "Reach", "neither Carol Reporter", "1/1", "print.reports.footer"), actor.messages());
    }

    @Test
    void theWordPrintAlsoPrintsAllReports() {
        grant(Permissions.TICKET_VIEW_ALL);
        FakeCommandActor actor = new FakeCommandActor(staff, "Staff");

        command.reports(actor, "print", null);

        assertEquals(Collections.singletonList("open"), reportStatuses);
        assertEquals(Arrays.asList("print.reports.open_header", "print.reports.empty", "print.reports.footer"),
                actor.messages());
    }

    @Test
    void aPageAfterThePrintFlagSelectsThatPageOfAllReports() {
        grant(Permissions.TICKET_VIEW_ALL);
        for (int i = 0; i < 9; i++)
            openReports.add(report("r" + i, "Target", Instant.parse("2026-06-01T10:00:00Z").plusSeconds(i), null));
        FakeCommandActor actor = new FakeCommandActor(staff, "Staff");

        command.reports(actor, "-p", "2");

        assertEquals(Arrays.asList("print.reports.open_header", "r0 Target Reporter", "2/2", "print.reports.footer"),
                actor.messages());
    }

    @Test
    void withoutMenusAllReportsArePrinted() {
        grant(Permissions.TICKET_VIEW_ALL);
        FakePlatform menulessProxy = new FakePlatform() {
            @Override
            public boolean areMenusAvailable() {
                return false;
            }
        };
        FakeCommandActor actor = new FakeCommandActor(staff, "Staff");

        commandOn(menulessProxy).reports(actor, null, null);

        assertEquals(Collections.singletonList("open"), reportStatuses);
        assertEquals("print.reports.footer", actor.lastMessage());
    }

    @Test
    void printingAllReportsNeedsTicketViewing() {
        grant(Permissions.PUNISHMENT_VIEW);
        FakeCommandActor actor = new FakeCommandActor(staff, "Staff");

        command.reports(actor, "-p", null);

        assertEquals(Collections.emptyList(), reportStatuses);
        assertEquals("general.no_permission", actor.lastMessage());
    }

    @Test
    void aFullListIsShownAsTheMostRecentReports() {
        grant(Permissions.TICKET_VIEW_ALL);
        for (int i = 0; i < ReportApi.MAX_REPORTS - 1; i++) openReports.add(report("r" + i, "Target", null, null));
        FakeCommandActor below = new FakeCommandActor(staff, "Staff");
        FakeCommandActor full = new FakeCommandActor(staff, "Staff");

        command.reports(below, "-p", null);
        openReports.add(report("last", "Target", null, null));
        command.reports(full, "-p", null);

        assertTrue(below.messages().contains("1/13"), below.messages().toString());
        assertTrue(full.messages().contains("1/13, 100 most recent"), full.messages().toString());
    }

    @Test
    void failedPlayerReportsAreNotShownAsNoReports() {
        grant(Permissions.PUNISHMENT_VIEW, Permissions.TICKET_VIEW_ALL);
        reportsAnswer = () -> Java8Collections.failedFuture(new ApiClientException(429, "Too many requests", "RATE_LIMITED"));

        assertEquals(Collections.singletonList("Reports failed: Too many requests"), printPlayerReports());
    }

    @Test
    void anUnsuccessfulReportsAnswerIsNotShownAsNoReports() {
        grant(Permissions.PUNISHMENT_VIEW, Permissions.TICKET_VIEW_ALL);
        reportsAnswer = () -> CompletableFuture.completedFuture(new ReportsResponse(Collections.emptyList(), 500));

        assertEquals(Collections.singletonList("Reports failed: The reports could not be loaded: status 500"), printPlayerReports());
    }

    private List<String> printPlayerReports() {
        FakeCommandActor actor = new FakeCommandActor(staff, "Staff");
        command.reports(actor, "Target", "-p");
        return actor.messages();
    }

    private ReportsCommand commandOn(FakePlatform platform) {
        return new ReportsCommand(TestHttpClients.connected(client), platform,
                cache, locale, PanelUrl.of("https://panel.example.com"),
                new StaffActionGate(() -> CoreState.RUNNING, cache, locale, null, new CommandOriginPolicy(CommandSourceSettings.NONE)));
    }

    private static ReportsResponse.Report report(String id, String reported, @Nullable Instant createdAt, @Nullable String content) {
        return report(id, reported, createdAt, null, content);
    }

    private static ReportsResponse.Report report(String id, String reported, @Nullable Instant createdAt, @Nullable String subject,
                                                 @Nullable String content) {
        return new ReportsResponse.Report(id, "custom", null, "Reporter", null, null, reported, subject, content, "Open",
                null, createdAt, Collections.emptyList());
    }

    private void grant(String... permissions) {
        cache.cacheStaffPermissions(staff, "Staff", "staff-1", "Helper", null, Arrays.asList(permissions));
    }
}
