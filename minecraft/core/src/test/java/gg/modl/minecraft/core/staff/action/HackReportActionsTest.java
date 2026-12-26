package gg.modl.minecraft.core.staff.action;

import gg.modl.minecraft.api.AbstractPlayer;
import gg.modl.minecraft.api.http.request.CreateTicketRequest;
import gg.modl.minecraft.api.http.response.CreateTicketResponse;
import gg.modl.minecraft.core.PluginServices;
import gg.modl.minecraft.core.TestHttpClients;
import gg.modl.minecraft.core.service.ReplayCaptureResult;
import gg.modl.minecraft.core.service.ReplayRecordingResult;
import gg.modl.minecraft.core.service.ReplayService;
import gg.modl.minecraft.core.service.TicketService;
import gg.modl.minecraft.core.support.FakeModlHttpClient;
import gg.modl.minecraft.core.support.TestPluginServices;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HackReportActionsTest {
    private final StaffActionFixture fixture = new StaffActionFixture();
    private final AbstractPlayer reporter = fixture.player("Reporter");
    private final AbstractPlayer target = fixture.player("Target");
    private final List<CreateTicketRequest> filed = new ArrayList<>();
    private final TicketService tickets = new TicketService(fixture.cache.getCooldowns(),
            TestHttpClients.connected(new FakeModlHttpClient() {
                @Override
                public CompletableFuture<CreateTicketResponse> createTicket(CreateTicketRequest request) {
                    filed.add(request);
                    return CompletableFuture.completedFuture(new CreateTicketResponse("123456", null, true, null));
                }
            }), fixture.platform, fixture.locale);
    private final RecordingVoiceCapture voice = new RecordingVoiceCapture();
    private final PendingReplay replay = new PendingReplay();
    private final PluginServices services = TestPluginServices.install(fixture.cache, fixture.locale);

    @AfterEach
    void uninstallServices() {
        PluginServices.uninstall(services);
    }

    @Test
    void theTicketIsAPlayerReportTaggedForCheatingWithALocalizedSubject() {
        fixture.locale.put("menus.report_actions.hack_report_subject", "Hack-Meldung: {player}");

        report(null, "fly");

        CreateTicketRequest request = filed.get(0);
        assertEquals("player", request.getType());
        assertEquals("normal", request.getPriority());
        assertEquals(Arrays.asList("report", "cheating"), request.getTags());
        assertEquals("Hack-Meldung: Target", request.getSubject());
        assertEquals("Details: fly", request.getDescription());
        assertNull(request.getReplayUrl());
    }

    @Test
    void anEmptyDetailLeavesTheDescriptionOut() {
        report(null, "");

        assertNull(filed.get(0).getDescription());
    }

    @Test
    void theTicketWaitsForTheReplayAndCarriesIt() {
        report(replay, null);
        assertTrue(filed.isEmpty());

        replay.capture.complete(ReplayCaptureResult.ok("replay-1"));

        assertEquals("replay-1", filed.get(0).getReplayUrl());
    }

    @Test
    void aFailedCaptureFilesTheTicketWithoutAReplay() {
        report(replay, null);

        replay.capture.completeExceptionally(new IllegalStateException("capture failed"));

        assertEquals(1, filed.size());
        assertNull(filed.get(0).getReplayUrl());
    }

    @Test
    void theTargetsVoiceIsRaisedBeforeTheReplayIsCaptured() {
        services.setVoiceCaptureService(voice);

        report(replay, null);

        assertEquals(1, replay.voiceRaisedAtCapture);
    }

    private void report(ReplayService replays, String details) {
        new HackReportActions(fixture.context, tickets, () -> replays, TestPluginServices.EVIDENCE)
                .report(fixture.actor(reporter), target, details);
    }

    private final class PendingReplay implements ReplayService {
        private final CompletableFuture<ReplayCaptureResult> capture = new CompletableFuture<>();
        private int voiceRaisedAtCapture;

        @Override
        public CompletableFuture<ReplayCaptureResult> captureReplayResult(UUID targetUuid, String targetName) {
            voiceRaisedAtCapture = voice.raised().size();
            return capture;
        }

        @Override
        public CompletableFuture<ReplayRecordingResult> startRecording(UUID targetUuid, String targetName) {
            throw new UnsupportedOperationException();
        }

        @Override
        public CompletableFuture<ReplayRecordingResult> stopRecording(UUID targetUuid, String targetName) {
            throw new UnsupportedOperationException();
        }

        @Override
        public CompletableFuture<ReplayRecordingResult> recordingStatus(UUID targetUuid, String targetName) {
            throw new UnsupportedOperationException();
        }
    }
}
