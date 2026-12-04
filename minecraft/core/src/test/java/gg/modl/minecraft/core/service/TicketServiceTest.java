package gg.modl.minecraft.core.service;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import gg.modl.minecraft.api.AbstractPlayer;
import gg.modl.minecraft.api.http.request.CreateTicketRequest;
import gg.modl.minecraft.api.http.response.CreateTicketResponse;
import gg.modl.minecraft.core.TestHttpClients;
import gg.modl.minecraft.core.cache.Cache;
import gg.modl.minecraft.core.cache.CachedProfileRegistry;
import gg.modl.minecraft.core.cache.PlayerConnection;
import gg.modl.minecraft.core.support.FakeCommandActor;
import gg.modl.minecraft.core.support.FakeModlHttpClient;
import gg.modl.minecraft.core.support.FakePlatform;
import gg.modl.minecraft.core.support.MapLocaleManager;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TicketServiceTest {
    @Test
    void escapesDynamicTicketUrlAndHoverValuesInClickableTicketMessage() {
        UUID senderUuid = UUID.fromString("123e4567-e89b-12d3-a456-426614174301");
        String message = "Complete \"Appeal\"";
        String clickText = "Open \"ticket\"\\now";
        String ticketUrl = "https://panel.example.com/ticket/id\"\\line\nnext?token=a b";
        String ticketId = "ticket\"\\id\nnext";
        MapLocaleManager localeManager = new MapLocaleManager()
                .put("messages.click_to_view", clickText)
                .put("messages.click_to_view_hover", "Hover " + ticketId);
        FakePlatform platform = new FakePlatform();
        TicketService service = new TicketService(new Cache(new CachedProfileRegistry()), null, platform, localeManager);

        service.sendTicketLink(new FakeCommandActor(senderUuid, "Reporter"), message, ticketId, ticketUrl);

        JsonArray extra = JsonParser.parseString(platform.lastJson()).getAsJsonObject().getAsJsonArray("extra");
        JsonObject link = extra.get(2).getAsJsonObject();
        assertEquals(message + ": ", extra.get(1).getAsJsonObject().get("text").getAsString());
        assertEquals(clickText, link.get("text").getAsString());
        assertEquals("open_url", link.getAsJsonObject("clickEvent").get("action").getAsString());
        assertEquals(ticketUrl, link.getAsJsonObject("clickEvent").get("value").getAsString());
        assertEquals("Hover " + ticketId, link.getAsJsonObject("hoverEvent").get("value").getAsString());
    }

    @Test
    void aReservationArmsTheCooldownTheReportEntryChecks() {
        UUID reporter = UUID.fromString("123e4567-e89b-12d3-a456-426614174305");
        CachedProfileRegistry registry = new CachedProfileRegistry();
        registry.createProfile(reporter, PlayerConnection.of(new Object()));
        MapLocaleManager localeManager = new MapLocaleManager().put("messages.ticket_cooldown", "Wait {seconds}s");
        TicketService service = new TicketService(new Cache(registry), null, new FakePlatform(), localeManager);
        FakeCommandActor actor = new FakeCommandActor(reporter, "Reporter");

        assertFalse(service.checkCooldown(actor, TicketKind.REPORT));
        assertNotNull(service.reserve(actor, TicketKind.REPORT));

        assertTrue(service.checkCooldown(actor, TicketKind.REPORT));
        assertEquals("Wait 60s", actor.lastMessage());
        assertNull(service.reserve(actor, TicketKind.REPORT));
        assertFalse(service.checkCooldown(actor, TicketKind.CHAT_REPORT));
    }

    @Test
    void aChatReportFromTheMenuAndFromTheCommandShareOneCooldown() {
        UUID reporter = UUID.fromString("123e4567-e89b-12d3-a456-426614174307");
        AbstractPlayer reporterPlayer = new AbstractPlayer(reporter, "Reporter", true);
        AbstractPlayer target = new AbstractPlayer(UUID.fromString("123e4567-e89b-12d3-a456-426614174308"), "Target", true);
        CachedProfileRegistry registry = new CachedProfileRegistry();
        registry.createProfile(reporter, PlayerConnection.of(new Object()));
        MapLocaleManager localeManager = new MapLocaleManager().put("messages.ticket_cooldown", "Wait {seconds}s");
        TicketService service = new TicketService(new Cache(registry), null, new FakePlatform(), localeManager);
        FakeCommandActor actor = new FakeCommandActor(reporter, "Reporter");
        ReportTicket fromCommand = ReportTicket.builder().reporter(reporterPlayer).target(target).chatReport(true)
                .chatLog(ReportChatLog.of(Collections.singletonList("Target: spam"))).build();
        ReportTicket fromMenu = ReportTicket.builder().reporter(reporterPlayer).target(target).chatReport(true)
                .reason("Spam").build();
        ReportTicket playerReport = ReportTicket.builder().reporter(reporterPlayer).target(target)
                .reason("Cheating").chatLog(ReportChatLog.empty()).build();

        assertNotNull(service.reserve(actor, fromCommand.kind()));

        assertNull(service.reserve(actor, fromMenu.kind()));
        assertNotNull(service.reserve(actor, playerReport.kind()));
    }

    @Test
    void twoSubmissionsStartedBeforeTheFirstCompletesCreateOneTicket() {
        UUID reporter = UUID.fromString("123e4567-e89b-12d3-a456-426614174306");
        TicketBackend backend = new TicketBackend();
        TicketService service = formTicketService(reporter, backend);
        FakeCommandActor actor = new FakeCommandActor(reporter, "Reporter");

        service.submitPlayerFormTicket(actor, "support", TicketKind.SUPPORT, null);
        service.submitPlayerFormTicket(actor, "support", TicketKind.SUPPORT, null);

        assertEquals(1, backend.requests.get());
        assertEquals("Wait 60s", actor.lastMessage());
    }

    @Test
    void aFailedSubmissionReleasesTheCooldown() {
        UUID reporter = UUID.fromString("123e4567-e89b-12d3-a456-426614174307");
        TicketBackend backend = new TicketBackend();
        TicketService service = formTicketService(reporter, backend);
        FakeCommandActor actor = new FakeCommandActor(reporter, "Reporter");

        service.submitPlayerFormTicket(actor, "support", TicketKind.SUPPORT, null);
        backend.pending.complete(new CreateTicketResponse(null, "rejected", null, false, null));

        assertFalse(service.checkCooldown(actor, TicketKind.SUPPORT));
        backend.pending = new CompletableFuture<>();
        service.submitPlayerFormTicket(actor, "support", TicketKind.SUPPORT, null);
        backend.pending.completeExceptionally(new IllegalStateException("boom"));

        assertFalse(service.checkCooldown(actor, TicketKind.SUPPORT));
        assertEquals(2, backend.requests.get());
    }

    @Test
    void aSuccessfulSubmissionKeepsTheCooldown() {
        UUID reporter = UUID.fromString("123e4567-e89b-12d3-a456-426614174308");
        TicketBackend backend = new TicketBackend();
        TicketService service = formTicketService(reporter, backend);
        FakeCommandActor actor = new FakeCommandActor(reporter, "Reporter");

        service.submitPlayerFormTicket(actor, "support", TicketKind.SUPPORT, null);
        backend.pending.complete(new CreateTicketResponse("123456", null, null, true, null));

        assertTrue(service.checkCooldown(actor, TicketKind.SUPPORT));
    }

    private static TicketService formTicketService(UUID reporter, TicketBackend backend) {
        CachedProfileRegistry registry = new CachedProfileRegistry();
        registry.createProfile(reporter, PlayerConnection.of(new Object()));
        MapLocaleManager localeManager = new MapLocaleManager()
                .put("messages.ticket_cooldown", "Wait {seconds}s")
                .withFallback(path -> path);
        FakePlatform platform = new FakePlatform().register(new AbstractPlayer(reporter, "Reporter", true));
        return new TicketService(new Cache(registry), TestHttpClients.connected(backend), platform, localeManager);
    }

    private static final class TicketBackend extends FakeModlHttpClient {
        private final AtomicInteger requests = new AtomicInteger();
        private volatile CompletableFuture<CreateTicketResponse> pending = new CompletableFuture<>();

        @Override
        public CompletableFuture<CreateTicketResponse> createUnfinishedTicket(CreateTicketRequest request) {
            requests.incrementAndGet();
            return pending;
        }
    }

    @Test
    void sendsNoLinkWhenTheBackendProvidedNoPublicUrl() {
        FakePlatform platform = new FakePlatform();
        TicketService service = new TicketService(new Cache(new CachedProfileRegistry()), null, platform, new MapLocaleManager());

        service.sendTicketLink(new FakeCommandActor(UUID.randomUUID(), "Reporter"), "View", "123456", null);

        assertNull(platform.lastJson());
    }
}
