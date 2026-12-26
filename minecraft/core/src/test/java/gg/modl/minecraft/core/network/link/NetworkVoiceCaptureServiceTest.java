package gg.modl.minecraft.core.network.link;

import gg.modl.minecraft.core.support.ManualScheduledExecutor;
import gg.modl.minecraft.core.support.RecordingPluginLogger;
import gg.modl.minecraft.core.voice.capture.VoiceBufferState;
import gg.modl.minecraft.core.voice.capture.VoiceCaptureOrder;
import gg.modl.minecraft.core.voice.capture.VoiceClipOutcome;
import gg.modl.proto.modl.v1.NetworkMember;
import gg.modl.proto.modl.v1.NetworkRosterEvent;
import gg.modl.proto.modl.v1.RealtimeEnvelope;
import gg.modl.proto.modl.v1.ServerRole;
import gg.modl.proto.modl.v1.VoiceBufferRank;
import gg.modl.proto.modl.v1.VoiceCaptureOutcome;
import gg.modl.proto.modl.v1.VoiceCaptureRequest;
import gg.modl.proto.modl.v1.VoiceCaptureRequesterKind;
import gg.modl.proto.modl.v1.VoiceCaptureResult;
import gg.modl.proto.modl.v1.VoiceCaptureView;
import gg.modl.proto.modl.v1.VoiceOfferAnswer;
import gg.modl.proto.modl.v1.VoiceOfferQuery;
import gg.modl.proto.modl.v1.VoiceBufferAnswer;
import gg.modl.proto.modl.v1.VoiceBufferQuery;
import gg.modl.proto.modl.v1.VoiceBufferStatus;
import gg.modl.voice.format.VoiceCaptureDeadlines;
import gg.modl.voice.format.VoiceCaptureLimits;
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
    private boolean voiceEvidence = true;
    private boolean linkAcceptsVoice = true;
    private boolean sendable = true;
    private final NetworkVoiceCaptureService service = new NetworkVoiceCaptureService(roster, placements, this::send,
            () -> voiceEvidence, () -> linkAcceptsVoice, scheduler, () -> NOW, new RecordingPluginLogger());

    @AfterEach
    void stop() {
        scheduler.shutdownNow();
    }

    @Test
    void aReportCaptureRunsOnlyOnTheServersReporterAndTargetSharedInTheWindow() {
        members("lobby", "survival", "creative");
        placed(TARGET, "lobby", NOW - 60_000L);
        placed(TARGET, "survival", NOW - 30_000L);
        placed(TARGET, "creative", NOW - 1_000L);
        placed(REPORTER, "lobby", NOW - 60_000L);
        placed(REPORTER, "survival", NOW - 30_000L);

        List<CompletableFuture<VoiceClipOutcome>> outcomes = service.captureVoice(
                VoiceCaptureOrder.report(REPORTER, TARGET, "Target", NOW));

        assertEquals(2, outcomes.size());
        assertEquals(2, sent.size());
        VoiceCaptureRequest first = sent.get(0);
        assertEquals("survival", first.getExpectedServer());
        assertEquals("lobby", sent.get(1).getExpectedServer());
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

        voiceEvidence = false;
        assertFalse(service.offersVoiceCapture(REPORTER, TARGET).get(5, TimeUnit.SECONDS));
        assertEquals(VoiceBufferState.OFF, service.bufferState(TARGET).get(5, TimeUnit.SECONDS));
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
        for (int index = 0; index < VoiceCaptureLimits.CLIPS_PER_TICKET + 2; index++) names.add("server-" + index);
        members(names.toArray(new String[0]));
        for (int index = 0; index < names.size(); index++) {
            placed(REPORTER, names.get(index), NOW - 10_000L + index);
            placed(TARGET, names.get(index), NOW - 10_000L + index);
        }

        List<CompletableFuture<VoiceClipOutcome>> outcomes = service.captureVoice(
                VoiceCaptureOrder.report(REPORTER, TARGET, "Target", NOW));

        assertEquals(VoiceCaptureLimits.CLIPS_PER_TICKET, outcomes.size());
        assertEquals("server-" + (names.size() - 1), sent.get(0).getExpectedServer());
    }

    @Test
    void aServerSharedWithTheReporterCountsEvenWhenTheTargetVisitedMoreServersSince() {
        List<String> names = new ArrayList<>();
        for (int index = 0; index < VoiceCaptureLimits.CLIPS_PER_TICKET + 1; index++) names.add("server-" + index);
        members(names.toArray(new String[0]));
        for (int index = 0; index < names.size(); index++) placed(TARGET, names.get(index), NOW - 10_000L + index);
        placed(REPORTER, "server-0", NOW - 10_000L);

        CompletableFuture<Boolean> offered = service.offersVoiceCapture(REPORTER, TARGET);
        List<CompletableFuture<VoiceClipOutcome>> outcomes = service.captureVoice(
                VoiceCaptureOrder.report(REPORTER, TARGET, "Target", NOW));

        assertEquals(1, offerQueries().size());
        assertEquals("server-0", offerQueries().get(0).getExpectedServer());
        assertFalse(offered.isDone());
        assertEquals(1, outcomes.size());
        assertEquals("server-0", sent.get(0).getExpectedServer());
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
        assertEquals(VoiceBufferState.UNKNOWN, service.bufferState(TARGET).get(5, TimeUnit.SECONDS));
    }

    @Test
    void theBufferStatusComesFromTheServersTheTargetWasOn() throws Exception {
        members("lobby", "survival");
        placed(TARGET, "lobby", NOW - 1_000L);
        placed(TARGET, "survival", NOW);

        CompletableFuture<VoiceBufferState> state = service.bufferState(TARGET);
        List<VoiceBufferQuery> queries = bufferQueries();
        assertEquals(2, queries.size());
        assertEquals("survival", queries.get(0).getExpectedServer());
        service.onBufferAnswer(VoiceBufferAnswer.newBuilder().setRequestId(queries.get(0).getRequestId())
                .setStatus(VoiceBufferStatus.VOICE_BUFFER_STATUS_NOT_BUFFERED).build());
        assertFalse(state.isDone());
        service.onBufferAnswer(VoiceBufferAnswer.newBuilder().setRequestId(queries.get(1).getRequestId())
                .setStatus(VoiceBufferStatus.VOICE_BUFFER_STATUS_BUFFERED).build());

        assertEquals(VoiceBufferState.BUFFERED, state.get(5, TimeUnit.SECONDS));
    }

    @Test
    void anExemptAnswerOutranksNotBufferedAndADisconnectSettlesTheRest() throws Exception {
        members("lobby", "survival");
        placed(TARGET, "lobby", NOW - 1_000L);
        placed(TARGET, "survival", NOW);

        CompletableFuture<VoiceBufferState> state = service.bufferState(TARGET);
        service.onBufferAnswer(VoiceBufferAnswer.newBuilder().setRequestId(bufferQueries().get(0).getRequestId())
                .setStatus(VoiceBufferStatus.VOICE_BUFFER_STATUS_EXEMPT).build());
        service.disconnected();

        assertEquals(VoiceBufferState.EXEMPT, state.get(5, TimeUnit.SECONDS));
    }

    @Test
    void theBufferStatusIsUnknownWhenNoServerAnswers() throws Exception {
        members("lobby");
        placed(TARGET, "lobby", NOW);

        CompletableFuture<VoiceBufferState> memberLeft = service.bufferState(TARGET);
        assertFalse(memberLeft.isDone());
        service.disconnected();
        sendable = false;
        CompletableFuture<VoiceBufferState> notSent = service.bufferState(TARGET);
        linkAcceptsVoice = false;
        CompletableFuture<VoiceBufferState> notLinked = service.bufferState(TARGET);

        assertEquals(VoiceBufferState.UNKNOWN, memberLeft.get(5, TimeUnit.SECONDS));
        assertEquals(VoiceBufferState.UNKNOWN, notSent.get(5, TimeUnit.SECONDS));
        assertEquals(VoiceBufferState.UNKNOWN, notLinked.get(5, TimeUnit.SECONDS));
    }

    @Test
    void theBufferStatusIsUnknownWhenTheAnswerComesTooLate() {
        ManualScheduledExecutor timeouts = new ManualScheduledExecutor();
        NetworkVoiceCaptureService timed = new NetworkVoiceCaptureService(roster, placements, this::send,
                () -> true, () -> true, timeouts, () -> NOW, new RecordingPluginLogger());
        members("lobby");
        placed(TARGET, "lobby", NOW);

        CompletableFuture<VoiceBufferState> state = timed.bufferState(TARGET);
        assertFalse(state.isDone());
        timeouts.advance(VoiceCaptureDeadlines.OFFER_MILLIS);

        assertEquals(VoiceBufferState.UNKNOWN, state.join());
    }

    private boolean send(RealtimeEnvelope envelope) {
        envelopes.add(envelope);
        if (envelope.hasVoiceCaptureRequest()) sent.add(envelope.getVoiceCaptureRequest());
        return sendable;
    }

    private List<VoiceOfferQuery> offerQueries() {
        List<VoiceOfferQuery> queries = new ArrayList<>();
        for (RealtimeEnvelope envelope : envelopes) {
            if (envelope.hasVoiceOfferQuery()) queries.add(envelope.getVoiceOfferQuery());
        }
        return queries;
    }

    private List<VoiceBufferQuery> bufferQueries() {
        List<VoiceBufferQuery> queries = new ArrayList<>();
        for (RealtimeEnvelope envelope : envelopes) {
            if (envelope.hasVoiceBufferQuery()) queries.add(envelope.getVoiceBufferQuery());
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
