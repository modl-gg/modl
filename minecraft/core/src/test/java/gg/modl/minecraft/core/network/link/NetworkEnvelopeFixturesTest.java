package gg.modl.minecraft.core.network.link;

import gg.modl.minecraft.core.mute.ChatMuteRoster;
import gg.modl.minecraft.core.util.Uuids;
import gg.modl.minecraft.core.network.Freeze;
import gg.modl.minecraft.core.network.MemberAction;
import gg.modl.minecraft.core.network.MemberActionKind;
import gg.modl.minecraft.core.network.MemberActionOutcome;
import gg.modl.minecraft.core.network.ModerationSnapshot;
import gg.modl.minecraft.core.network.ModerationState;
import gg.modl.minecraft.core.network.ProxyBackend;
import gg.modl.minecraft.core.network.StaffSessionState;
import gg.modl.minecraft.core.replay.ActiveRecording;
import gg.modl.minecraft.core.replay.RecordingOrigin;
import gg.modl.minecraft.core.replay.ReplayCaptureStatus;
import gg.modl.minecraft.core.replay.ReplayMemory;
import gg.modl.minecraft.core.replay.ReplayRecordingOutcome;
import gg.modl.minecraft.core.replay.ReplayRecordingResult;
import gg.modl.minecraft.core.support.FakePlatform;
import gg.modl.minecraft.core.support.RecordingPluginLogger;
import gg.modl.minecraft.core.voice.VoiceMuteRoster;
import gg.modl.proto.fixtures.NetworkEnvelopeFixtures;
import gg.modl.proto.modl.v1.ModerationStateEvent;
import gg.modl.proto.modl.v1.RealtimeEnvelope;
import gg.modl.proto.modl.v1.ReplayCaptureRequest;
import gg.modl.proto.modl.v1.ReplayCaptureResult;
import gg.modl.proto.modl.v1.VoiceMuteRosterEvent;
import gg.modl.minecraft.core.voice.capture.VoiceBufferState;
import gg.modl.minecraft.core.voice.capture.VoiceCaptureOrder;
import gg.modl.minecraft.core.voice.capture.VoiceClipOutcome;
import gg.modl.proto.modl.v1.VoiceBufferRank;
import gg.modl.proto.modl.v1.VoiceCaptureRequest;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;

import static gg.modl.proto.fixtures.NetworkEnvelopeFixtures.CORE_INSTANCE;
import static gg.modl.proto.fixtures.NetworkEnvelopeFixtures.MEMBER_NAME;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NetworkEnvelopeFixturesTest {
    private final UUID staff = UUID.fromString(NetworkEnvelopeFixtures.STAFF);
    private final UUID target = UUID.fromString(NetworkEnvelopeFixtures.TARGET);
    private final List<RealtimeEnvelope> sent = new ArrayList<>();

    @Test
    void aCoreSendsAndAMemberReadsTheSharedModerationBytes() {
        ModerationSnapshot snapshot = new ModerationSnapshot("e1", 7, new ModerationState(
                Collections.singletonMap(target, new Freeze(staff, 42L)),
                Collections.singletonMap(staff, new StaffSessionState(true, true, target))));

        assertArrayEquals(NetworkEnvelopeFixtures.CORE_MODERATION_STATE.bytes(),
                RealtimeEnvelope.newBuilder().setModerationState(ModerationStateProtos.pages(snapshot).get(0)).build().toByteArray());
        ModerationStateEvent received = NetworkEnvelopeFixtures.MEMBER_MODERATION_STATE.envelope().getModerationState();
        assertEquals(CORE_INSTANCE, received.getSourceInstanceId());
        assertEquals(snapshot, ModerationStateProtos.fromProto(received));
    }

    @Test
    void aCoreSendsTheSharedProxyServersBytes() {
        List<RealtimeEnvelope> reported = new ArrayList<>();
        ProxyServersReporter reporter = new ProxyServersReporter(() -> Collections.singletonList(
                new ProxyBackend(MEMBER_NAME, NetworkEnvelopeFixtures.MEMBER_ADDRESS)), reported::add, new RecordingPluginLogger());

        reporter.connected();

        assertEquals(1, reported.size());
        assertArrayEquals(NetworkEnvelopeFixtures.CORE_PROXY_SERVERS.bytes(), reported.get(0).toByteArray());
    }

    @Test
    void aMemberSendsAndACoreReadsTheSharedActionBytes() {
        MemberAction action = new MemberAction("action-1", MemberActionKind.TOGGLE_FREEZE_TARGET, staff, target, null, null, null, false);

        assertArrayEquals(NetworkEnvelopeFixtures.MEMBER_ACTION.bytes(),
                RealtimeEnvelope.newBuilder().setMemberAction(MemberActionProtos.toProto(action)).build().toByteArray());
        assertEquals(action.stampedBy(MEMBER_NAME, "lobby-instance", false),
                MemberActionProtos.fromProto(NetworkEnvelopeFixtures.CORE_MEMBER_ACTION.envelope().getMemberAction()));
    }

    @Test
    void aCoreSendsAndAMemberReadsTheSharedResultBytes() {
        assertArrayEquals(NetworkEnvelopeFixtures.CORE_ACTION_RESULT.bytes(), RealtimeEnvelope.newBuilder()
                .setMemberActionResult(MemberActionProtos.toResult("action-1", MemberActionOutcome.ACCEPTED, staff))
                .build().toByteArray());
        assertEquals(MemberActionOutcome.ACCEPTED, MemberActionProtos.outcomeOf(
                NetworkEnvelopeFixtures.MEMBER_ACTION_RESULT.envelope().getMemberActionResult().getStatus()));
    }

    @Test
    void aCoreSendsAndAMemberReadsTheSharedCaptureRequestBytes() {
        ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor();
        try {
            assertFalse(new NetworkReplayService(new FakePlatform().onServer(target, MEMBER_NAME), sharedRoster(), sent::add,
                    () -> true, scheduler, () -> 0, new RecordingPluginLogger()).captureReplayResult(target, "Steve").isDone());
        } finally {
            scheduler.shutdownNow();
        }

        ReplayCaptureRequest request = sent.get(0).getReplayCaptureRequest().toBuilder().setRequestId("capture-1").build();
        assertArrayEquals(NetworkEnvelopeFixtures.CORE_CAPTURE_REQUEST.bytes(),
                RealtimeEnvelope.newBuilder().setReplayCaptureRequest(request).build().toByteArray());
        ReplayCaptureRequest received = NetworkEnvelopeFixtures.MEMBER_CAPTURE_REQUEST.envelope().getReplayCaptureRequest();
        assertEquals(CORE_INSTANCE, received.getRequesterInstanceId());
        assertEquals(target, Uuids.parse(received.getTargetUuid()));
    }

    @Test
    void aMemberSendsAndACoreReadsTheSharedCaptureResultBytes() {
        ReplayCaptureResult answer = ReplayCaptureResult.newBuilder().setRequestId("capture-1")
                .setOutcome(NetworkMemberLink.outcomeOf(ReplayCaptureStatus.OK)).setReplayId("replay-1").build();

        assertArrayEquals(NetworkEnvelopeFixtures.MEMBER_CAPTURE_RESULT.bytes(),
                RealtimeEnvelope.newBuilder().setReplayCaptureResult(answer).build().toByteArray());
        assertEquals("replay-1", NetworkReplayService.resultOf(
                NetworkEnvelopeFixtures.CORE_CAPTURE_RESULT.envelope().getReplayCaptureResult()).getReplayId());
    }

    @Test
    void aCoreSendsAndAMemberReadsTheSharedRecordRequestBytes() {
        ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor();
        try {
            assertFalse(new NetworkReplayService(new FakePlatform().onServer(target, MEMBER_NAME), sharedRoster(), sent::add,
                    () -> true, scheduler, () -> 0, new RecordingPluginLogger()).startRecording(target, "Steve").isDone());
        } finally {
            scheduler.shutdownNow();
        }

        ReplayCaptureRequest request = sent.get(0).getReplayCaptureRequest().toBuilder().setRequestId("record-1").build();
        assertArrayEquals(NetworkEnvelopeFixtures.CORE_RECORD_REQUEST.bytes(),
                RealtimeEnvelope.newBuilder().setReplayCaptureRequest(request).build().toByteArray());
        assertEquals(CORE_INSTANCE, NetworkEnvelopeFixtures.MEMBER_RECORD_REQUEST.envelope().getReplayCaptureRequest()
                .getRequesterInstanceId());
    }

    @Test
    void aMemberSendsAndACoreReadsTheSharedRecordingResultBytes() {
        ReplayRecordingResult status = ReplayRecordingResult.of(ReplayRecordingOutcome.OK,
                new ActiveRecording(RecordingOrigin.STAFF, 65_000L), new ReplayMemory(3L * 1024 * 1024, 64L * 1024 * 1024, 1));

        assertArrayEquals(NetworkEnvelopeFixtures.MEMBER_RECORDING_RESULT.bytes(), RealtimeEnvelope.newBuilder()
                .setReplayCaptureResult(ReplayRecordingProtos.toResult("record-1", status)).build().toByteArray());
        assertEquals(status, ReplayRecordingProtos.fromResult(
                NetworkEnvelopeFixtures.CORE_RECORDING_RESULT.envelope().getReplayCaptureResult()));
    }

    @Test
    void aCoreReportsItsPlayersAsTheSharedBytes() {
        new HostedPlayersReporter(() -> Collections.singletonMap(staff, ""), sent::add, new RecordingPluginLogger(),
                System::currentTimeMillis).connected();

        assertEquals(1, sent.size());
        assertArrayEquals(NetworkEnvelopeFixtures.CORE_HOSTED_PLAYERS.bytes(), sent.get(0).toByteArray());
    }

    @Test
    void aCoreReportsWhereItsPlayersAreAsTheSharedBytes() {
        new HostedPlayersReporter(() -> Collections.singletonMap(staff, MEMBER_NAME), sent::add, new RecordingPluginLogger(),
                System::currentTimeMillis).connected();

        assertEquals(2, sent.size());
        assertArrayEquals(NetworkEnvelopeFixtures.CORE_HOSTED_PLACEMENTS.bytes(), sent.get(1).toByteArray());
    }

    @Test
    void aCoreSendsItsVoiceMutesAsTheSharedRosterBytes() {
        VoiceMuteRoster roster = new VoiceMuteRoster(failure -> { });
        roster.mute(staff, VoiceMuteRoster.PERMANENT);
        new VoiceRosterPublisher(roster, new ChatMuteRoster(), sent::add, () -> true, System::currentTimeMillis, new RecordingPluginLogger()).connected();

        assertEquals(1, sent.size());
        VoiceMuteRosterEvent published = sent.get(0).getVoiceMuteRoster().toBuilder().setEpoch(NetworkEnvelopeFixtures.VOICE_EPOCH).build();
        assertArrayEquals(NetworkEnvelopeFixtures.CORE_VOICE_ROSTER.bytes(),
                RealtimeEnvelope.newBuilder().setVoiceMuteRoster(published).build().toByteArray());
    }

    @Test
    void aMemberReportsOnlyItsCountAsTheSharedBytes() {
        new HostedPlayerCountReporter(() -> 1, sent::add).connected();

        assertEquals(1, sent.size());
        assertArrayEquals(NetworkEnvelopeFixtures.MEMBER_HOSTED_PLAYERS.bytes(), sent.get(0).toByteArray());
    }

    @Test
    void aCoreSendsAndReadsTheSharedVoiceCaptureBytes() throws Exception {
        ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor();
        try {
            NetworkVoiceCaptureService voice = sharedVoice(scheduler);

            CompletableFuture<VoiceClipOutcome> clip = voice.captureVoice(VoiceCaptureOrder.report(staff, target, "Steve",
                    NetworkEnvelopeFixtures.VOICE_UNTIL_MS)).get(0);
            String requestId = sent.get(0).getVoiceCaptureRequest().getRequestId();
            assertArrayEquals(NetworkEnvelopeFixtures.CORE_VOICE_CAPTURE_REQUEST.bytes(), withRequestId(sent.get(0)).toByteArray());
            voice.onResult(NetworkEnvelopeFixtures.CORE_VOICE_CAPTURE_RESULT.envelope().getVoiceCaptureResult().toBuilder()
                    .setRequestId(requestId).build());
            assertEquals(NetworkEnvelopeFixtures.VOICE_CLIP_ID, clip.get(5, TimeUnit.SECONDS).getClipId());

            CompletableFuture<Boolean> offered = voice.offersVoiceCapture(staff, target);
            assertArrayEquals(NetworkEnvelopeFixtures.CORE_VOICE_OFFER_QUERY.bytes(), withRequestId(sent.get(1)).toByteArray());
            voice.onOfferAnswer(NetworkEnvelopeFixtures.CORE_VOICE_OFFER_ANSWER.envelope().getVoiceOfferAnswer().toBuilder()
                    .setRequestId(sent.get(1).getVoiceOfferQuery().getRequestId()).build());
            assertTrue(offered.get(5, TimeUnit.SECONDS));

            CompletableFuture<VoiceBufferState> state = voice.bufferState(target);
            assertArrayEquals(NetworkEnvelopeFixtures.CORE_VOICE_BUFFER_QUERY.bytes(), withRequestId(sent.get(2)).toByteArray());
            voice.onBufferAnswer(NetworkEnvelopeFixtures.CORE_VOICE_BUFFER_ANSWER.envelope().getVoiceBufferAnswer().toBuilder()
                    .setRequestId(sent.get(2).getVoiceBufferQuery().getRequestId()).build());
            assertEquals(VoiceBufferState.BUFFERED, state.get(5, TimeUnit.SECONDS));

            voice.raiseBuffering(target, VoiceBufferRank.VOICE_BUFFER_RANK_REPORTED);
            assertArrayEquals(NetworkEnvelopeFixtures.CORE_VOICE_BUFFER_RANK.bytes(), sent.get(3).toByteArray());
        } finally {
            scheduler.shutdownNow();
        }
    }

    @Test
    void aMemberReadsTheSharedVoiceRequestBytes() {
        VoiceCaptureRequest request = NetworkEnvelopeFixtures.MEMBER_VOICE_CAPTURE_REQUEST.envelope().getVoiceCaptureRequest();
        assertEquals(CORE_INSTANCE, request.getRequesterInstanceId());
        assertFalse(request.hasTicketId());
        assertEquals(target, Uuids.parse(NetworkEnvelopeFixtures.MEMBER_VOICE_OFFER_QUERY.envelope().getVoiceOfferQuery().getTargetUuid()));
        assertEquals(target, Uuids.parse(NetworkEnvelopeFixtures.MEMBER_VOICE_BUFFER_QUERY.envelope().getVoiceBufferQuery().getTargetUuid()));
        assertEquals(VoiceBufferRank.VOICE_BUFFER_RANK_REPORTED,
                NetworkEnvelopeFixtures.MEMBER_VOICE_BUFFER_RANK.envelope().getVoiceBufferRank().getRank());
    }

    @Test
    void aMemberAnswersVoiceQueriesWithTheSharedBytes() {
        assertArrayEquals(NetworkEnvelopeFixtures.MEMBER_VOICE_OFFER_ANSWER.bytes(), NetworkMemberLink.offerAnswer(
                NetworkEnvelopeFixtures.MEMBER_VOICE_OFFER_QUERY.envelope().getVoiceOfferQuery(), true).toByteArray());
        assertArrayEquals(NetworkEnvelopeFixtures.MEMBER_VOICE_BUFFER_ANSWER.bytes(), NetworkMemberLink.bufferAnswer(
                NetworkEnvelopeFixtures.MEMBER_VOICE_BUFFER_QUERY.envelope().getVoiceBufferQuery(), VoiceBufferState.BUFFERED).toByteArray());
    }

    private NetworkVoiceCaptureService sharedVoice(ScheduledExecutorService scheduler) {
        RecentPlacements placements = new RecentPlacements(() -> 120_000L);
        Map<UUID, String> moved = new HashMap<>();
        moved.put(staff, MEMBER_NAME);
        moved.put(target, MEMBER_NAME);
        placements.changed(moved, Collections.<UUID>emptyList(), NetworkEnvelopeFixtures.VOICE_UNTIL_MS);
        return new NetworkVoiceCaptureService(sharedRoster(), placements, envelope -> sent.add(envelope), () -> true, () -> true,
                scheduler, () -> NetworkEnvelopeFixtures.VOICE_UNTIL_MS, new RecordingPluginLogger());
    }

    private static RealtimeEnvelope withRequestId(RealtimeEnvelope envelope) {
        RealtimeEnvelope.Builder fixed = envelope.toBuilder();
        if (envelope.hasVoiceCaptureRequest()) {
            fixed.setVoiceCaptureRequest(envelope.getVoiceCaptureRequest().toBuilder().setRequestId(NetworkEnvelopeFixtures.VOICE_REQUEST_ID));
        } else if (envelope.hasVoiceOfferQuery()) {
            fixed.setVoiceOfferQuery(envelope.getVoiceOfferQuery().toBuilder().setRequestId(NetworkEnvelopeFixtures.VOICE_REQUEST_ID));
        } else if (envelope.hasVoiceBufferQuery()) {
            fixed.setVoiceBufferQuery(envelope.getVoiceBufferQuery().toBuilder().setRequestId(NetworkEnvelopeFixtures.VOICE_REQUEST_ID));
        }
        return fixed.build();
    }

    @Test
    void aCoreReadsTheSharedRosterBytes() {
        assertTrue(sharedRoster().isEnforcedOn(MEMBER_NAME));
    }

    @Test
    void aCoreSendsAndAMemberExecutesTheSharedStatWipeBytes() {
        new NetworkStatWipeExecutor(sharedRoster(), sent::add)
                .executeStatWipe("Steve", target.toString(), "wipe-1", (outcome, server) -> { });
        assertArrayEquals(NetworkEnvelopeFixtures.CORE_STAT_WIPES.bytes(), sent.get(0).toByteArray());

        List<String> wiped = new ArrayList<>();
        NetworkMemberLink link = NetworkMemberLink.builder()
                .statWipes((username, uuid, punishmentId) -> wiped.add(username + ":" + punishmentId))
                .logger(new RecordingPluginLogger())
                .build();
        link.onStatWipes(NetworkEnvelopeFixtures.MEMBER_STAT_WIPES.envelope().getStatWipePush());
        assertEquals(Collections.singletonList("Steve:wipe-1"), wiped);
    }

    private static NetworkRoster sharedRoster() {
        NetworkRoster roster = new NetworkRoster();
        roster.replace(NetworkEnvelopeFixtures.CORE_ROSTER.envelope().getNetworkRoster());
        return roster;
    }
}
