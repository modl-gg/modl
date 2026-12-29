package gg.modl.minecraft.core.ticket;

import gg.modl.minecraft.api.AbstractPlayer;
import gg.modl.minecraft.api.http.PanelUnavailableException;
import gg.modl.minecraft.api.http.request.CreateTicketRequest;
import gg.modl.minecraft.api.http.response.CreateTicketResponse;
import gg.modl.minecraft.core.PluginServices;
import gg.modl.minecraft.core.TestHttpClients;
import gg.modl.minecraft.core.cache.Cache;
import gg.modl.minecraft.core.cache.CachedProfileRegistry;
import gg.modl.minecraft.core.cache.CooldownReservation;
import gg.modl.minecraft.core.cache.PlayerConnection;
import gg.modl.minecraft.core.chat.ReportChatLog;
import gg.modl.minecraft.core.evidence.EvidenceCapture;
import gg.modl.minecraft.core.mute.MuteLedgers;
import gg.modl.minecraft.core.support.FakeCommandActor;
import gg.modl.minecraft.core.support.FakeModlHttpClient;
import gg.modl.minecraft.core.support.FakePlatform;
import gg.modl.minecraft.core.support.MapLocaleManager;
import gg.modl.minecraft.core.support.TestPluginServices;
import gg.modl.minecraft.core.text.ChatText;
import gg.modl.minecraft.core.text.TextClick;
import gg.modl.minecraft.core.text.TextRun;
import gg.modl.minecraft.core.voice.capture.VoiceBufferState;
import gg.modl.minecraft.core.voice.capture.VoiceCaptureOrder;
import gg.modl.minecraft.core.voice.capture.VoiceCaptureService;
import gg.modl.minecraft.core.voice.capture.VoiceClipOutcome;
import gg.modl.proto.modl.v1.VoiceBufferRank;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TicketServiceTest {
    private static final AbstractPlayer REPORTER =
            new AbstractPlayer(UUID.fromString("123e4567-e89b-12d3-a456-426614174301"), "Reporter", true);
    private static final AbstractPlayer TARGET =
            new AbstractPlayer(UUID.fromString("123e4567-e89b-12d3-a456-426614174302"), "Target", true);
    private static final CompletableFuture<EvidenceCapture> NO_EVIDENCE =
            CompletableFuture.completedFuture(EvidenceCapture.NONE);
    private static final List<String> FAILED_LINES = Arrays.asList("submitting", "failed_submit", "try_again");

    private final CachedProfileRegistry registry = new CachedProfileRegistry(MuteLedgers.unscheduled());
    private final Cache cache = new Cache(registry);
    private final TicketBackend backend = new TicketBackend();
    private final FakePlatform platform = new FakePlatform().register(REPORTER);
    private final MapLocaleManager locale = new MapLocaleManager()
            .put("messages.ticket_cooldown", "Wait {seconds}s")
            .withFallback(path -> path.substring(path.lastIndexOf('.') + 1));
    private final TicketService service =
            new TicketService(cache.getCooldowns(), TestHttpClients.connected(backend), platform, locale);
    private final FakeCommandActor actor = new FakeCommandActor(REPORTER.getUuid(), REPORTER.getUsername());
    private final List<String> replies = new ArrayList<>();
    private final List<String> created = new ArrayList<>();

    @AfterEach
    void uninstallServices() {
        PluginServices.installed().ifPresent(PluginServices::uninstall);
    }

    @Test
    void keepsDynamicTicketUrlAndHoverValuesLiteralInTheClickableTicketMessage() {
        String message = "Complete \"Appeal\"";
        String clickText = "Open \"ticket\"\\now";
        String ticketUrl = "https://panel.example.com/ticket/id\"\\line\nnext?token=a b";
        String ticketId = "ticket\"\\id\nnext";
        locale.put("messages.click_to_view", clickText).put("messages.click_to_view_hover", "Hover " + ticketId);

        service.sendTicketLink(actor, ChatText.fromLegacy(message), ticketId, ticketUrl);

        ChatText sent = platform.lastText();
        TextRun link = sent.runs().get(sent.runs().size() - 1);
        assertEquals(message + ": " + clickText, sent.plainText());
        assertEquals(clickText, link.text());
        assertEquals(TextClick.openUrl(ticketUrl), link.click());
        assertEquals("Hover " + ticketId, link.hover().plainText());
    }

    @Test
    void sendsNoLinkWhenTheBackendProvidedNoPublicUrl() {
        service.sendTicketLink(actor, ChatText.literal("View"), "123456", null);

        assertNull(platform.lastText());
    }

    @Test
    void aStartedReportArmsTheCooldownTheReportEntryChecks() {
        assertFalse(service.checkCooldown(actor, TicketKind.REPORT));
        assertNotNull(start(playerReport()));

        assertTrue(service.checkCooldown(actor, TicketKind.REPORT));
        assertEquals("Wait 60s", actor.lastMessage());
        assertNull(start(playerReport()));
        assertEquals(Collections.singletonList("Wait 60s"), replies);
        assertFalse(service.checkCooldown(actor, TicketKind.CHAT_REPORT));
    }

    @Test
    void aChatReportFromTheMenuAndFromTheCommandShareOneCooldown() {
        ReportTicket fromCommand = ReportTicket.builder().reporter(REPORTER).target(TARGET).chatReport(true)
                .chatLog(ReportChatLog.of(Collections.singletonList("Target: spam"))).build();
        ReportTicket fromMenu = ReportTicket.builder().reporter(REPORTER).target(TARGET).chatReport(true)
                .reason("Spam").build();

        assertNotNull(start(fromCommand));

        assertNull(start(fromMenu));
        assertNotNull(start(playerReport()));
    }

    @Test
    void aRejoinKeepsTheCooldown() {
        PlayerConnection first = PlayerConnection.of(new Object());
        registry.createProfile(REPORTER.getUuid(), first);
        assertNotNull(start(playerReport()));

        registry.destroyProfile(REPORTER.getUuid(), first);
        registry.createProfile(REPORTER.getUuid(), PlayerConnection.of(new Object()));

        assertTrue(service.checkCooldown(actor, TicketKind.REPORT));
    }

    @Test
    void aReportRaisesTheTargetsVoiceBufferOnceAndNotOnACooldown() {
        RecordingVoiceCapture voice = new RecordingVoiceCapture();
        TestPluginServices.install(cache, locale).setVoiceCaptureService(voice);

        start(playerReport());
        start(playerReport());

        assertEquals(Collections.singletonList(TARGET.getUuid() + ":" + VoiceBufferRank.VOICE_BUFFER_RANK_REPORTED), voice.raised);
    }

    @Test
    void aReportIsFiledWithItsEvidenceAndHandsItsIdOn() {
        CompletableFuture<EvidenceCapture> evidence = new CompletableFuture<>();
        submit(evidence);
        assertEquals(Collections.singletonList("submitting"), replies);
        assertTrue(backend.requests.isEmpty());

        evidence.complete(new EvidenceCapture("replay-1", Collections.singletonList("clip-1")));
        assertTrue(created.isEmpty());
        backend.pending.complete(new CreateTicketResponse("123456", null, true, "https://panel.example.com/ticket/123456"));

        CreateTicketRequest request = backend.requests.get(0);
        assertEquals("replay-1", request.getReplayUrl());
        assertEquals(Collections.singletonList("clip-1"), request.getVoiceClipIds());
        assertEquals(Collections.singletonList("123456"), created);
        assertEquals(Arrays.asList("submitting", "success", "ticket_id"), replies);
        assertEquals("view_ticket_label: click_to_view", platform.lastText().plainText());
        assertTrue(service.checkCooldown(actor, TicketKind.REPORT));
    }

    @Test
    void aRefusedReportCanBeSentAgain() {
        submit(NO_EVIDENCE);

        backend.pending.complete(new CreateTicketResponse(null, "rejected", false, null));

        assertFailedAndReleased();
    }

    @Test
    void aReportWhoseRequestFailedCanBeSentAgain() {
        submit(NO_EVIDENCE);

        backend.pending.completeExceptionally(new IllegalStateException("boom"));

        assertFailedAndReleased();
    }

    @Test
    void aReportWhoseRequestCouldNotStartCanBeSentAgain() {
        backend.startFailure = new IllegalStateException("not connected");

        submit(NO_EVIDENCE);

        assertFailedAndReleased();
    }

    @Test
    void aReportWhoseEvidenceFailedCanBeSentAgain() {
        CompletableFuture<EvidenceCapture> evidence = new CompletableFuture<>();
        submit(evidence);

        evidence.completeExceptionally(new IllegalStateException("capture failed"));

        assertFailedAndReleased();
        assertTrue(backend.requests.isEmpty());
    }

    @Test
    void anUnavailablePanelIsNamedAndReleasesTheCooldown() {
        submit(NO_EVIDENCE);

        backend.pending.completeExceptionally(new PanelUnavailableException("http://panel", 503, "down"));

        assertEquals(Arrays.asList("submitting", "panel_unavailable"), replies);
        assertFalse(service.checkCooldown(actor, TicketKind.REPORT));
    }

    @ParameterizedTest
    @CsvSource({"SUPPORT,support", "BUG,bug", "APPLICATION,application"})
    void aFormTicketCarriesTheTypeOfItsKindAndNormalPriority(TicketKind kind, String type) {
        service.submitPlayerFormTicket(actor, kind, "Form: ");

        CreateTicketRequest request = backend.requests.get(0);
        assertEquals(type, request.getType());
        assertEquals("normal", request.getPriority());
        assertEquals("Form: Reporter", request.getSubject());
    }

    @Test
    void twoFormsStartedBeforeTheFirstCompletesCreateOneTicket() {
        service.submitPlayerFormTicket(actor, TicketKind.SUPPORT, null);
        service.submitPlayerFormTicket(actor, TicketKind.SUPPORT, null);

        assertEquals(1, backend.requests.size());
        assertEquals("Wait 60s", actor.lastMessage());
    }

    @Test
    void aFailedFormReleasesTheCooldownAndASuccessfulOneKeepsIt() {
        service.submitPlayerFormTicket(actor, TicketKind.SUPPORT, null);
        backend.pending.complete(new CreateTicketResponse(null, "rejected", false, null));

        assertEquals(Arrays.asList("creating", "failed_create", "try_again"), actor.messages());
        assertFalse(service.checkCooldown(actor, TicketKind.SUPPORT));

        backend.pending = new CompletableFuture<>();
        service.submitPlayerFormTicket(actor, TicketKind.SUPPORT, null);
        backend.pending.complete(new CreateTicketResponse("123456", null, true, null));

        assertTrue(service.checkCooldown(actor, TicketKind.SUPPORT));
    }

    private void assertFailedAndReleased() {
        assertEquals(FAILED_LINES, replies);
        assertTrue(created.isEmpty());
        assertFalse(service.checkCooldown(actor, TicketKind.REPORT));
    }

    private void submit(CompletableFuture<EvidenceCapture> evidence) {
        ReportTicket report = playerReport();
        CooldownReservation reservation = start(report);
        assertNotNull(reservation);
        service.submitReport(REPORTER.getUuid(), this::reply, report, reservation, evidence, created::add);
    }

    private CooldownReservation start(ReportTicket report) {
        return service.startReport(REPORTER.getUuid(), this::reply, report);
    }

    private void reply(ChatText text) {
        replies.add(text.plainText());
    }

    private static ReportTicket playerReport() {
        return ReportTicket.builder().reporter(REPORTER).target(TARGET)
                .reason("Cheating").chatLog(ReportChatLog.empty()).build();
    }

    private static final class TicketBackend extends FakeModlHttpClient {
        private final List<CreateTicketRequest> requests = new ArrayList<>();
        private CompletableFuture<CreateTicketResponse> pending = new CompletableFuture<>();
        private RuntimeException startFailure;

        @Override
        public CompletableFuture<CreateTicketResponse> createTicket(CreateTicketRequest request) {
            return record(request);
        }

        @Override
        public CompletableFuture<CreateTicketResponse> createUnfinishedTicket(CreateTicketRequest request) {
            return record(request);
        }

        private CompletableFuture<CreateTicketResponse> record(CreateTicketRequest request) {
            if (startFailure != null) throw startFailure;
            requests.add(request);
            return pending;
        }
    }

    private static final class RecordingVoiceCapture implements VoiceCaptureService {
        private final List<String> raised = new ArrayList<>();

        @Override
        public CompletableFuture<Boolean> offersVoiceCapture(UUID reporter, UUID target) {
            return CompletableFuture.completedFuture(false);
        }

        @Override
        public CompletableFuture<VoiceBufferState> bufferState(UUID target) {
            return CompletableFuture.completedFuture(VoiceBufferState.UNKNOWN);
        }

        @Override
        public void raiseBuffering(UUID target, VoiceBufferRank rank) {
            raised.add(target + ":" + rank);
        }

        @Override
        public List<CompletableFuture<VoiceClipOutcome>> captureVoice(VoiceCaptureOrder order) {
            return Collections.emptyList();
        }
    }
}
