package gg.modl.proto.fixtures;

import gg.modl.proto.modl.v1.FrozenPlayer;
import gg.modl.proto.modl.v1.HostedPlayersEvent;
import gg.modl.proto.modl.v1.MemberActionKind;
import gg.modl.proto.modl.v1.MemberActionRequest;
import gg.modl.proto.modl.v1.MemberActionResult;
import gg.modl.proto.modl.v1.MemberActionStatus;
import gg.modl.proto.modl.v1.ModerationStateEvent;
import gg.modl.proto.modl.v1.NetworkMember;
import gg.modl.proto.modl.v1.NetworkRosterEvent;
import gg.modl.proto.modl.v1.PlayerPlacement;
import gg.modl.proto.modl.v1.ProxiedServer;
import gg.modl.proto.modl.v1.ProxyServersEvent;
import gg.modl.proto.modl.v1.RealtimeEnvelope;
import gg.modl.proto.modl.v1.ReplayCaptureOutcome;
import gg.modl.proto.modl.v1.ReplayCaptureRequest;
import gg.modl.proto.modl.v1.ReplayCaptureResult;
import gg.modl.proto.modl.v1.ReplayMemoryUse;
import gg.modl.proto.modl.v1.ReplayRecordingOrigin;
import gg.modl.proto.modl.v1.ReplayRecordingState;
import gg.modl.proto.modl.v1.ReplayRequestAction;
import gg.modl.proto.modl.v1.ServerRole;
import gg.modl.proto.modl.v1.StaffSession;
import gg.modl.proto.modl.v1.StatWipePushEvent;
import gg.modl.proto.modl.v1.SyncPendingStatWipe;
import gg.modl.proto.modl.v1.VoiceBufferAnswer;
import gg.modl.proto.modl.v1.VoiceBufferQuery;
import gg.modl.proto.modl.v1.VoiceBufferRank;
import gg.modl.proto.modl.v1.VoiceBufferRankRequest;
import gg.modl.proto.modl.v1.VoiceBufferStatus;
import gg.modl.proto.modl.v1.VoiceCaptureOutcome;
import gg.modl.proto.modl.v1.VoiceCaptureReason;
import gg.modl.proto.modl.v1.VoiceCaptureRequest;
import gg.modl.proto.modl.v1.VoiceCaptureRequesterKind;
import gg.modl.proto.modl.v1.VoiceCaptureResult;
import gg.modl.proto.modl.v1.VoiceCaptureView;
import gg.modl.proto.modl.v1.VoiceMuteEntry;
import gg.modl.proto.modl.v1.VoiceMuteRosterEvent;
import gg.modl.proto.modl.v1.VoiceOfferAnswer;
import gg.modl.proto.modl.v1.VoiceOfferQuery;

import static gg.modl.proto.fixtures.NetworkEnvelopeFixtures.CORE_INSTANCE;
import static gg.modl.proto.fixtures.NetworkEnvelopeFixtures.MEMBER_ADDRESS;
import static gg.modl.proto.fixtures.NetworkEnvelopeFixtures.MEMBER_NAME;
import static gg.modl.proto.fixtures.NetworkEnvelopeFixtures.NETWORK_VOICE_SOURCE;
import static gg.modl.proto.fixtures.NetworkEnvelopeFixtures.STAFF;
import static gg.modl.proto.fixtures.NetworkEnvelopeFixtures.TARGET;
import static gg.modl.proto.fixtures.NetworkEnvelopeFixtures.VOICE_CLIP_ID;
import static gg.modl.proto.fixtures.NetworkEnvelopeFixtures.VOICE_EPOCH;
import static gg.modl.proto.fixtures.NetworkEnvelopeFixtures.VOICE_REQUEST_ID;
import static gg.modl.proto.fixtures.NetworkEnvelopeFixtures.VOICE_UNTIL_MS;

public final class NetworkEnvelopeFixtureMessages {
    static final String MEMBER_INSTANCE = "lobby-instance";
    static final String PLUGIN_VERSION = "3.0.0";
    static final String ACTION_ID = "action-1";
    static final String CAPTURE_ID = "capture-1";
    static final String REPLAY_ID = "replay-1";
    static final String RECORD_ID = "record-1";
    static final long RECORDING_MS = 65_000L;
    static final long MEMORY_USED_BYTES = 3L * 1024 * 1024;
    static final long MEMORY_LIMIT_BYTES = 64L * 1024 * 1024;
    static final String TARGET_NAME = "Steve";
    static final String WIPE_ID = "wipe-1";

    private NetworkEnvelopeFixtureMessages() {
    }

    public static RealtimeEnvelope of(NetworkEnvelopeFixtures fixture) {
        return switch (fixture) {
            case CORE_MODERATION_STATE -> envelope().setModerationState(moderationState()).build();
            case MEMBER_MODERATION_STATE -> envelope().setModerationState(moderationState().setSourceInstanceId(CORE_INSTANCE)).build();
            case MEMBER_ACTION -> envelope().setMemberAction(memberAction()).build();
            case CORE_MEMBER_ACTION -> envelope().setMemberAction(memberAction().setMemberName(MEMBER_NAME).setMemberInstanceId(MEMBER_INSTANCE)).build();
            case CORE_ACTION_RESULT, MEMBER_ACTION_RESULT -> envelope().setMemberActionResult(MemberActionResult.newBuilder()
                    .setRequestId(ACTION_ID)
                    .setStatus(MemberActionStatus.MEMBER_ACTION_STATUS_ACCEPTED)
                    .setActorUuid(STAFF)).build();
            case CORE_CAPTURE_REQUEST -> envelope().setReplayCaptureRequest(captureRequest()).build();
            case MEMBER_CAPTURE_REQUEST -> envelope().setReplayCaptureRequest(captureRequest().setRequesterInstanceId(CORE_INSTANCE)).build();
            case CORE_RECORD_REQUEST -> envelope().setReplayCaptureRequest(recordRequest()).build();
            case MEMBER_RECORD_REQUEST -> envelope().setReplayCaptureRequest(recordRequest().setRequesterInstanceId(CORE_INSTANCE)).build();
            case MEMBER_RECORDING_RESULT, CORE_RECORDING_RESULT -> envelope().setReplayCaptureResult(ReplayCaptureResult.newBuilder()
                    .setRequestId(RECORD_ID)
                    .setOutcome(ReplayCaptureOutcome.REPLAY_CAPTURE_OUTCOME_OK)
                    .setRecording(ReplayRecordingState.newBuilder()
                            .setOrigin(ReplayRecordingOrigin.REPLAY_RECORDING_ORIGIN_STAFF)
                            .setRecordingMs(RECORDING_MS))
                    .setMemory(ReplayMemoryUse.newBuilder()
                            .setUsedBytes(MEMORY_USED_BYTES)
                            .setLimitBytes(MEMORY_LIMIT_BYTES)
                            .setRecordings(1))).build();
            case MEMBER_CAPTURE_RESULT, CORE_CAPTURE_RESULT -> envelope().setReplayCaptureResult(ReplayCaptureResult.newBuilder()
                    .setRequestId(CAPTURE_ID)
                    .setOutcome(ReplayCaptureOutcome.REPLAY_CAPTURE_OUTCOME_OK)
                    .setReplayId(REPLAY_ID)).build();
            case CORE_HOSTED_PLAYERS -> envelope().setHostedPlayers(HostedPlayersEvent.newBuilder()
                    .setReplace(true)
                    .addJoinedUuids(STAFF)
                    .setSequence(1)
                    .setOnlineCount(1)
                    .setSnapshotComplete(true)).build();
            case MEMBER_HOSTED_PLAYERS -> envelope().setHostedPlayers(HostedPlayersEvent.newBuilder()
                    .setSequence(1)
                    .setOnlineCount(1)).build();
            case CORE_ROSTER -> envelope().setNetworkRoster(NetworkRosterEvent.newBuilder()
                    .addMembers(NetworkMember.newBuilder()
                            .setInstanceId(MEMBER_INSTANCE)
                            .setName(MEMBER_NAME)
                            .setRole(ServerRole.SERVER_ROLE_MEMBER)
                            .setPluginVersion(PLUGIN_VERSION)
                            .setOnlinePlayers(1))).build();
            case CORE_STAT_WIPES, MEMBER_STAT_WIPES -> envelope().setStatWipePush(StatWipePushEvent.newBuilder()
                    .addStatWipes(SyncPendingStatWipe.newBuilder()
                            .setMinecraftUuid(TARGET)
                            .setUsername(TARGET_NAME)
                            .setPunishmentId(WIPE_ID))).build();
            case CORE_PROXY_SERVERS -> envelope().setProxyServers(ProxyServersEvent.newBuilder()
                    .addServers(ProxiedServer.newBuilder().setName(MEMBER_NAME).setAddress(MEMBER_ADDRESS))).build();
            case CORE_HOSTED_PLACEMENTS -> envelope().setHostedPlayers(HostedPlayersEvent.newBuilder()
                    .addPlacements(PlayerPlacement.newBuilder().setMinecraftUuid(STAFF).setServerName(MEMBER_NAME))
                    .setSequence(2)
                    .setOnlineCount(1)
                    .setSnapshotComplete(true)).build();
            case CORE_VOICE_ROSTER -> envelope().setVoiceMuteRoster(voiceRoster()).build();
            case MEMBER_VOICE_ROSTER -> envelope().setVoiceMuteRoster(voiceRoster().setSourceInstanceId(NETWORK_VOICE_SOURCE)).build();
            case CORE_VOICE_CAPTURE_REQUEST -> envelope().setVoiceCaptureRequest(voiceCaptureRequest()).build();
            case MEMBER_VOICE_CAPTURE_REQUEST -> envelope().setVoiceCaptureRequest(voiceCaptureRequest()
                    .setRequesterInstanceId(CORE_INSTANCE)).build();
            case MEMBER_VOICE_CAPTURE_RESULT, CORE_VOICE_CAPTURE_RESULT -> envelope().setVoiceCaptureResult(VoiceCaptureResult.newBuilder()
                    .setRequestId(VOICE_REQUEST_ID)
                    .setOutcome(VoiceCaptureOutcome.VOICE_CAPTURE_OUTCOME_CAPTURED)
                    .setClipId(VOICE_CLIP_ID)).build();
            case CORE_VOICE_OFFER_QUERY, MEMBER_VOICE_OFFER_QUERY -> envelope().setVoiceOfferQuery(VoiceOfferQuery.newBuilder()
                    .setRequestId(VOICE_REQUEST_ID)
                    .setTargetUuid(TARGET)
                    .setReporterUuid(STAFF)
                    .setExpectedServer(MEMBER_NAME)).build();
            case MEMBER_VOICE_OFFER_ANSWER, CORE_VOICE_OFFER_ANSWER -> envelope().setVoiceOfferAnswer(VoiceOfferAnswer.newBuilder()
                    .setRequestId(VOICE_REQUEST_ID)
                    .setHeard(true)).build();
            case CORE_VOICE_BUFFER_QUERY, MEMBER_VOICE_BUFFER_QUERY -> envelope().setVoiceBufferQuery(VoiceBufferQuery.newBuilder()
                    .setRequestId(VOICE_REQUEST_ID)
                    .setTargetUuid(TARGET)
                    .setExpectedServer(MEMBER_NAME)).build();
            case MEMBER_VOICE_BUFFER_ANSWER, CORE_VOICE_BUFFER_ANSWER -> envelope().setVoiceBufferAnswer(VoiceBufferAnswer.newBuilder()
                    .setRequestId(VOICE_REQUEST_ID)
                    .setStatus(VoiceBufferStatus.VOICE_BUFFER_STATUS_BUFFERED)).build();
            case CORE_VOICE_BUFFER_RANK, MEMBER_VOICE_BUFFER_RANK -> envelope().setVoiceBufferRank(VoiceBufferRankRequest.newBuilder()
                    .setTargetUuid(TARGET)
                    .setExpectedServer(MEMBER_NAME)
                    .setRank(VoiceBufferRank.VOICE_BUFFER_RANK_REPORTED)).build();
        };
    }

    private static RealtimeEnvelope.Builder envelope() {
        return RealtimeEnvelope.newBuilder();
    }

    private static ModerationStateEvent.Builder moderationState() {
        return ModerationStateEvent.newBuilder()
                .setEpoch("e1")
                .setRevision(7)
                .addFrozen(FrozenPlayer.newBuilder().setMinecraftUuid(TARGET).setStaffUuid(STAFF).setFrozenAt(42))
                .addStaff(StaffSession.newBuilder().setMinecraftUuid(STAFF).setStaffMode(true).setVanished(true).setTargetUuid(TARGET));
    }

    private static VoiceMuteRosterEvent.Builder voiceRoster() {
        return VoiceMuteRosterEvent.newBuilder()
                .setEpoch(VOICE_EPOCH)
                .setRevision(1)
                .setPage(0)
                .setPageCount(1)
                .addEntries(VoiceMuteEntry.newBuilder().setMinecraftUuid(STAFF));
    }

    private static VoiceCaptureRequest.Builder voiceCaptureRequest() {
        return VoiceCaptureRequest.newBuilder()
                .setRequestId(VOICE_REQUEST_ID)
                .setTargetUuid(TARGET)
                .setExpectedServer(MEMBER_NAME)
                .setRequesterKind(VoiceCaptureRequesterKind.VOICE_CAPTURE_REQUESTER_KIND_CORE)
                .setReporterUuid(STAFF)
                .setReason(VoiceCaptureReason.VOICE_CAPTURE_REASON_REPORT)
                .setView(VoiceCaptureView.VOICE_CAPTURE_VIEW_REPORTER)
                .setUntilMs(VOICE_UNTIL_MS);
    }

    private static MemberActionRequest.Builder memberAction() {
        return MemberActionRequest.newBuilder()
                .setRequestId(ACTION_ID)
                .setKind(MemberActionKind.MEMBER_ACTION_KIND_TOGGLE_FREEZE_TARGET)
                .setActorUuid(STAFF)
                .setTargetUuid(TARGET);
    }

    private static ReplayCaptureRequest.Builder captureRequest() {
        return replayRequest(CAPTURE_ID, ReplayRequestAction.REPLAY_REQUEST_ACTION_CAPTURE);
    }

    private static ReplayCaptureRequest.Builder recordRequest() {
        return replayRequest(RECORD_ID, ReplayRequestAction.REPLAY_REQUEST_ACTION_START_RECORDING);
    }

    private static ReplayCaptureRequest.Builder replayRequest(String requestId, ReplayRequestAction action) {
        return ReplayCaptureRequest.newBuilder()
                .setRequestId(requestId)
                .setTargetUuid(TARGET)
                .setTargetName(TARGET_NAME)
                .setExpectedServer(MEMBER_NAME)
                .setAction(action);
    }
}
