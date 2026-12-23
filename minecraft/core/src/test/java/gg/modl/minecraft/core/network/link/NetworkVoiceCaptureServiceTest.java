package gg.modl.minecraft.core.network.link;

import gg.modl.minecraft.core.voice.capture.VoiceBufferState;
import gg.modl.minecraft.core.voice.capture.VoiceCaptureOrder;
import gg.modl.minecraft.core.voice.capture.VoiceClipOutcome;
import gg.modl.proto.modl.v1.NetworkMember;
import gg.modl.proto.modl.v1.NetworkRosterEvent;
import gg.modl.proto.modl.v1.RealtimeEnvelope;
import gg.modl.proto.modl.v1.ServerRole;
import gg.modl.minecraft.core.evidence.EvidenceCapture;
import gg.modl.proto.modl.v1.VoiceBufferRank;
import gg.modl.proto.modl.v1.VoiceCaptureOutcome;
import gg.modl.proto.modl.v1.VoiceCaptureRequest;
import gg.modl.proto.modl.v1.VoiceCaptureRequesterKind;
import gg.modl.proto.modl.v1.VoiceCaptureResult;
import gg.modl.proto.modl.v1.VoiceCaptureView;
import gg.modl.proto.modl.v1.VoiceOfferAnswer;
import gg.modl.proto.modl.v1.VoiceOfferQuery;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NetworkVoiceCaptureServiceTest {
    private static final UUID REPORTER = UUID.randomUUID();
    private static final UUID TARGET = UUID.randomUUID();
    private static final long NOW = 10_000_000L;

    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor();
    private final NetworkRoster roster = new NetworkRoster();
    private final RecentPlacements placements = new RecentPlacements(() -> 120_000L);
    private final List<RealtimeEnvelope> envelopes = new ArrayList<>();
    private final List<VoiceCaptureRequest> sent = new ArrayList<>();
    private boolean voiceAccepted = true;
    private final NetworkVoiceCaptureService service = new NetworkVoiceCaptureService(roster, placements, this::send,
            () -> voiceAccepted, scheduler, () -> NOW);

    @AfterEach
    void stop() {
        scheduler.shutdownNow();
    }

    @Test
    void aReportCaptureRunsOnEveryConnectedServerTheTargetVisitedInTheWindow() {
        members("lobby", "survival");
        placed(TARGET, "lobby", NOW - 60_000L);
        placed(TARGET, "survival", NOW - 1_000L);
        placed(REPORTER, "lobby", NOW - 60_000L);

        List<CompletableFuture<VoiceClipOutcome>> outcomes = service.captureVoice(
                VoiceCaptureOrder.report(REPORTER, TARGET, "Target", NOW));

        assertEquals(2, outcomes.size());
        assertEquals(2, sent.size());
        VoiceCaptureRequest first = sent.get(0);
        assertEquals("survival", first.getExpectedServer());
        assertEquals(VoiceCaptureRequesterKind.VOICE_CAPTURE_REQUESTER_KIND_CORE, first.getRequesterKind());
        assertEquals(VoiceCaptureView.VOICE_CAPTURE_VIEW_REPORTER, first.getView());
        assertEquals(REPORTER.toString(), first.getReporterUuid());
        assertEquals(NOW, first.getUntilMs());
    }

    @Test
    void aResultFromTheMemberCompletesItsCapture() throws Exception {
        members("lobby");
        placed(TARGET, "lobby", NOW);
        CompletableFuture<VoiceClipOutcome> outcome = service.captureVoice(
                VoiceCaptureOrder.staff(TARGET, "Target", NOW)).get(0);

        service.onResult(VoiceCaptureResult.newBuilder().setRequestId(sent.get(0).getRequestId())
                .setOutcome(VoiceCaptureOutcome.VOICE_CAPTURE_OUTCOME_CAPTURED).setClipId("clip-1").build());

        assertEquals("clip-1", outcome.get().getClipId());
    }

    @Test
    void aDisconnectEndsEveryPendingCapture() throws Exception {
        members("lobby");
        placed(TARGET, "lobby", NOW);
        CompletableFuture<VoiceClipOutcome> outcome = service.captureVoice(
                VoiceCaptureOrder.staff(TARGET, "Target", NOW)).get(0);

        service.disconnected();

        assertEquals(VoiceCaptureOutcome.VOICE_CAPTURE_OUTCOME_NO_SERVER_CONNECTED, outcome.get().getOutcome());
    }

    @Test
    void voiceIsOfferedOnlyWhenAServerBothSharedSaysTheReporterHeardTheTarget() throws Exception {
        members("lobby", "survival");
        placed(TARGET, "lobby", NOW);
        placed(REPORTER, "survival", NOW);
        assertFalse(service.offersVoiceCapture(REPORTER, TARGET).get(5, TimeUnit.SECONDS));
        assertTrue(offerQueries().isEmpty());

        placed(REPORTER, "lobby", NOW);
        CompletableFuture<Boolean> offered = service.offersVoiceCapture(REPORTER, TARGET);
        VoiceOfferQuery query = offerQueries().get(0);
        assertEquals("lobby", query.getExpectedServer());
        assertEquals(REPORTER.toString(), query.getReporterUuid());
        assertFalse(offered.isDone());
        service.onOfferAnswer(VoiceOfferAnswer.newBuilder().setRequestId(query.getRequestId()).setHeard(true).build());
        assertTrue(offered.get(5, TimeUnit.SECONDS));

        CompletableFuture<Boolean> notHeard = service.offersVoiceCapture(REPORTER, TARGET);
        service.onOfferAnswer(VoiceOfferAnswer.newBuilder().setRequestId(offerQueries().get(1).getRequestId()).setHeard(false).build());
        assertFalse(notHeard.get(5, TimeUnit.SECONDS));

        voiceAccepted = false;
        assertFalse(service.offersVoiceCapture(REPORTER, TARGET).get(5, TimeUnit.SECONDS));
        assertEquals(VoiceBufferState.OFF, service.bufferState(TARGET));
    }

    @Test
    void anOfferNobodyAnswersEndsUnheardOnDisconnect() throws Exception {
        members("lobby");
        placed(TARGET, "lobby", NOW);
        placed(REPORTER, "lobby", NOW);
        CompletableFuture<Boolean> offered = service.offersVoiceCapture(REPORTER, TARGET);

        service.disconnected();

        assertFalse(offered.get(5, TimeUnit.SECONDS));
    }

    @Test
    void aReportCaptureAsksAtMostAsManyServersAsATicketCarriesNewestFirst() {
        List<String> names = new ArrayList<>();
        for (int index = 0; index < EvidenceCapture.MAX_VOICE_CLIPS + 2; index++) names.add("server-" + index);
        members(names.toArray(new String[0]));
        for (int index = 0; index < names.size(); index++) placed(TARGET, names.get(index), NOW - 10_000L + index);

        List<CompletableFuture<VoiceClipOutcome>> outcomes = service.captureVoice(
                VoiceCaptureOrder.report(REPORTER, TARGET, "Target", NOW));

        assertEquals(EvidenceCapture.MAX_VOICE_CLIPS, outcomes.size());
        assertEquals("server-" + (names.size() - 1), sent.get(0).getExpectedServer());
    }

    @Test
    void aReportRaisesTheTargetsBufferingOnTheServersTheyWereOn() {
        members("lobby");
        placed(TARGET, "lobby", NOW);

        service.raiseBuffering(TARGET, VoiceBufferRank.VOICE_BUFFER_RANK_REPORTED);

        RealtimeEnvelope raised = envelopes.get(0);
        assertEquals("lobby", raised.getVoiceBufferRank().getExpectedServer());
        assertEquals(VoiceBufferRank.VOICE_BUFFER_RANK_REPORTED, raised.getVoiceBufferRank().getRank());
    }

    @Test
    void aTargetOnNoConnectedServerIsRefusedWithoutARequest() throws Exception {
        placed(TARGET, "lobby", NOW);

        CompletableFuture<VoiceClipOutcome> outcome = service.captureVoice(
                VoiceCaptureOrder.staff(TARGET, "Target", NOW)).get(0);

        assertTrue(sent.isEmpty());
        assertEquals(VoiceCaptureOutcome.VOICE_CAPTURE_OUTCOME_NO_SERVER_CONNECTED, outcome.get().getOutcome());
        assertEquals(VoiceBufferState.NOT_BUFFERED, service.bufferState(TARGET));
    }

    private boolean send(RealtimeEnvelope envelope) {
        envelopes.add(envelope);
        if (envelope.hasVoiceCaptureRequest()) sent.add(envelope.getVoiceCaptureRequest());
        return true;
    }

    private List<VoiceOfferQuery> offerQueries() {
        List<VoiceOfferQuery> queries = new ArrayList<>();
        for (RealtimeEnvelope envelope : envelopes) {
            if (envelope.hasVoiceOfferQuery()) queries.add(envelope.getVoiceOfferQuery());
        }
        return queries;
    }

    private void members(String... names) {
        NetworkRosterEvent.Builder event = NetworkRosterEvent.newBuilder();
        for (String name : names) {
            event.addMembers(NetworkMember.newBuilder().setName(name).setRole(ServerRole.SERVER_ROLE_MEMBER));
        }
        roster.replace(event.build());
    }

    private void placed(UUID player, String server, long atMs) {
        Map<UUID, String> moved = new HashMap<>();
        moved.put(player, server);
        placements.changed(moved, Collections.<UUID>emptyList(), atMs);
    }
}
