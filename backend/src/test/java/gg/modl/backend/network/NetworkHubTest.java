package gg.modl.backend.network;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import gg.modl.update.plugin.UnmetRequirement;
import gg.modl.update.plugin.PluginUpdateProblem;
import gg.modl.update.plugin.PluginUpdateStatus;
import gg.modl.update.plugin.PluginUpdateReport;
import gg.modl.update.plugin.PluginUpdateTarget;
import gg.modl.proto.modl.v1.ServerUpdateRequirement;
import gg.modl.proto.modl.v1.ServerUpdateStatus;
import gg.modl.proto.modl.v1.ServerUpdateReport;
import gg.modl.proto.modl.v1.ServerUpdateTarget;
import gg.modl.update.version.ReleaseVersion;
import gg.modl.backend.update.compat.PluginTargets;
import gg.modl.backend.update.ReleaseBuild;
import gg.modl.backend.instance.MinecraftCredential;
import gg.modl.backend.instance.ServerLimits;
import gg.modl.backend.media.MediaKind;
import gg.modl.backend.realtime.auth.RealtimePrincipal;
import gg.modl.backend.realtime.lifecycle.RealtimeConnectionClosedEvent;
import gg.modl.backend.realtime.state.RealtimeConnectionState;
import gg.modl.backend.realtime.state.RealtimeOutbox;
import gg.modl.backend.serverkey.ServerKey;
import gg.modl.backend.serverkey.ServerKeyScope;
import gg.modl.backend.serverkey.service.ServerKeyCache;
import gg.modl.backend.support.MutableClock;
import gg.modl.backend.support.TestServers;
import gg.modl.backend.voice.settings.VoiceChatSettings;
import gg.modl.proto.fixtures.NetworkEnvelopeFixtures;
import gg.modl.proto.modl.v1.ChatMuteEntry;
import gg.modl.proto.modl.v1.FeatureSettingsEvent;
import gg.modl.proto.modl.v1.FrozenPlayer;
import gg.modl.proto.modl.v1.HostedPlayersEvent;
import gg.modl.proto.modl.v1.LiveWatchListEvent;
import gg.modl.proto.modl.v1.MemberActionKind;
import gg.modl.proto.modl.v1.MemberActionRequest;
import gg.modl.proto.modl.v1.MemberActionResult;
import gg.modl.proto.modl.v1.MemberActionStatus;
import gg.modl.proto.modl.v1.ModerationStateEvent;
import gg.modl.proto.modl.v1.NetworkResendRequest;
import gg.modl.proto.modl.v1.PlayerPlacement;
import gg.modl.proto.modl.v1.ProxiedServer;
import gg.modl.proto.modl.v1.ProxyServersEvent;
import gg.modl.proto.modl.v1.RealtimeCloseCode;
import gg.modl.proto.modl.v1.RealtimeEnvelope.PayloadCase;
import gg.modl.proto.modl.v1.RealtimeEnvelope;
import gg.modl.proto.modl.v1.ReplayCaptureOutcome;
import gg.modl.proto.modl.v1.ReplayCaptureRequest;
import gg.modl.proto.modl.v1.ReplayCaptureResult;
import gg.modl.proto.modl.v1.ReplayRequestAction;
import gg.modl.proto.modl.v1.ReplaySettings;
import gg.modl.proto.modl.v1.ServerFeatureStatus;
import gg.modl.proto.modl.v1.ServerRole;
import gg.modl.proto.modl.v1.StatWipePushEvent;
import gg.modl.proto.modl.v1.SyncPendingStatWipe;
import gg.modl.proto.modl.v1.Topic;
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
import gg.modl.proto.modl.v1.VoiceFeatureStatus;
import gg.modl.proto.modl.v1.VoiceMuteEntry;
import gg.modl.proto.modl.v1.VoiceMuteRosterEvent;
import gg.modl.proto.modl.v1.VoiceOfferAnswer;
import gg.modl.proto.modl.v1.VoiceOfferQuery;
import gg.modl.proto.modl.v1.VoiceSettings;
import gg.modl.voice.format.VoiceCaptureLimits;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.socket.WebSocketSession;

class NetworkHubTest {
    private final PluginTargets pluginTargets = new PluginTargets(ReleaseBuild.of(ReleaseVersion.parse("3.0.0"),
        ReleaseVersion.parse("3.0.0")), event -> announceTarget());
    private static final String STAFF = "0f8fad5b-d9cb-469f-a165-70867728950e";
    private static final String TARGET = "1f8fad5b-d9cb-469f-a165-70867728950e";

    private final MutableClock clock = new MutableClock(Instant.parse("2026-11-22T12:00:00Z"));
    private final RecordingOutbound outbound = new RecordingOutbound();
    private final ServerKeyCache serverKeys = mock(ServerKeyCache.class);
    private final NetworkSessionRegistry registry = new NetworkSessionRegistry();
    private final StatWipeDeliveries statWipeDeliveries = new StatWipeDeliveries(clock);
    private final CaptureRequests captures = new CaptureRequests(clock);
    private HostedPlayerIndex hostedPlayers;
    private NetworkWatchLists watchLists;
    private NetworkHub hub;

    @BeforeEach
    void setUp() {
        hub = hubOver(registry, captures, FeatureSettingsEvent::getDefaultInstance);
        when(serverKeys.findById("lobby-key")).thenReturn(Optional.of(key(false)));
    }

    @Test
    void aMemberActionIsStampedRoutedToTheCoreAndAnsweredBack() {
        RealtimeConnectionState core = core("proxy-instance");
        RealtimeConnectionState member = member("lobby-key", "lobby");

        assertThat(hub.accept(member, envelope(action(MemberActionKind.MEMBER_ACTION_KIND_TOGGLE_VANISH, "r1").toBuilder()
            .setMemberName("spoofed").setProxyCommandGranted(true).build()))).isEqualTo(NetworkHub.Disposition.HANDLED);

        MemberActionRequest forwarded = only(core, PayloadCase.MEMBER_ACTION).getMemberAction();
        assertThat(forwarded.getMemberName()).isEqualTo("lobby");
        assertThat(forwarded.getProxyCommandGranted()).isFalse();
        assertThat(forwarded.getMemberInstanceId()).isEqualTo("lobby-instance");

        hub.accept(core, RealtimeEnvelope.newBuilder().setMemberActionResult(MemberActionResult.newBuilder()
            .setRequestId("r1").setStatus(MemberActionStatus.MEMBER_ACTION_STATUS_ACCEPTED)).build());
        MemberActionResult answer = only(member, PayloadCase.MEMBER_ACTION_RESULT).getMemberActionResult();
        assertThat(answer.getStatus()).isEqualTo(MemberActionStatus.MEMBER_ACTION_STATUS_ACCEPTED);
        assertThat(answer.getActorUuid()).isEqualTo(STAFF);
    }

    @Test
    void aProxyCommandNeedsTheGrantAndAToggleTakesEffectAtOnce() {
        RealtimeConnectionState core = core("proxy-instance");
        RealtimeConnectionState member = member("lobby-key", "lobby");

        hub.accept(member, proxyCommand("p1"));
        assertThat(only(member, PayloadCase.MEMBER_ACTION_RESULT).getMemberActionResult().getStatus())
            .isEqualTo(MemberActionStatus.MEMBER_ACTION_STATUS_NOT_PERMITTED);
        assertThat(outbound.to(core.getConnectionId())).extracting(RealtimeEnvelope::getPayloadCase)
            .doesNotContain(PayloadCase.MEMBER_ACTION);

        hub.refreshGrants(key(true));
        clock.advance(Duration.ofSeconds(2));
        hub.accept(member, proxyCommand("p2"));

        assertThat(only(core, PayloadCase.MEMBER_ACTION).getMemberAction().getProxyCommandGranted()).isTrue();
    }

    @Test
    void withoutACoreTheMemberHearsNoCoreAndPendingActionsEndWhenTheCoreLeaves() {
        RealtimeConnectionState member = member("lobby-key", "lobby");
        hub.accept(member, envelope(action(MemberActionKind.MEMBER_ACTION_KIND_TOGGLE_VANISH, "r1")));
        assertThat(only(member, PayloadCase.MEMBER_ACTION_RESULT).getMemberActionResult().getStatus())
            .isEqualTo(MemberActionStatus.MEMBER_ACTION_STATUS_NO_CORE);

        RealtimeConnectionState core = core("proxy-instance");
        outbound.sent.clear();
        hub.accept(member, envelope(action(MemberActionKind.MEMBER_ACTION_KIND_TOGGLE_VANISH, "r2")));
        hub.onClosed(new RealtimeConnectionClosedEvent(core));

        assertThat(only(member, PayloadCase.MEMBER_ACTION_RESULT).getMemberActionResult())
            .satisfies(result -> {
                assertThat(result.getRequestId()).isEqualTo("r2");
                assertThat(result.getStatus()).isEqualTo(MemberActionStatus.MEMBER_ACTION_STATUS_NO_CORE);
            });
    }

    @Test
    void anActionGoesToTheCoreThatHostsTheActor() {
        RealtimeConnectionState first = core("proxy-a");
        RealtimeConnectionState second = core("proxy-b");
        RealtimeConnectionState member = member("lobby-key", "lobby");
        hub.accept(second, RealtimeEnvelope.newBuilder().setHostedPlayers(HostedPlayersEvent.newBuilder()
            .setReplace(true).addJoinedUuids(STAFF).setOnlineCount(1)).build());

        hub.accept(member, envelope(action(MemberActionKind.MEMBER_ACTION_KIND_TOGGLE_VANISH, "r1")));

        assertThat(outbound.to(first.getConnectionId())).extracting(RealtimeEnvelope::getPayloadCase)
            .doesNotContain(PayloadCase.MEMBER_ACTION);
        assertThat(only(second, PayloadCase.MEMBER_ACTION).getMemberAction().getRequestId()).isEqualTo("r1");
    }

    @Test
    void onlyCoresPublishModerationAndMembersGetTheLatestCachedState() {
        RealtimeConnectionState core = core("proxy-instance");
        RealtimeConnectionState early = member("lobby-key", "lobby");

        assertThat(hub.accept(early, moderation("e1", 1))).isEqualTo(NetworkHub.Disposition.FORBIDDEN);
        hub.accept(core, moderation("e1", 7).toBuilder()
            .setModerationState(moderation("e1", 7).getModerationState().toBuilder().setSourceInstanceId("spoofed")).build());

        RecordingOutbound.Sent delivered = outbound.sent.stream()
            .filter(sent -> sent.connectionId().equals(early.getConnectionId())).findFirst().orElseThrow();
        assertThat(delivered.slot()).isEqualTo("moderation:proxy-instance");
        assertThat(delivered.envelope().getModerationState().getSourceInstanceId()).isEqualTo("proxy-instance");

        when(serverKeys.findById("survival-key")).thenReturn(Optional.of(new ServerKey("survival-key", "survival",
            ServerKeyScope.BEHIND_PROXY, false, "s".repeat(64), "abcdefgh", null, Instant.EPOCH, null)));
        RealtimeConnectionState late = member("survival-key", "survival");
        assertThat(only(late, PayloadCase.MODERATION_STATE).getModerationState().getRevision()).isEqualTo(7);
    }

    @Test
    void aDepartedCoreIsRetiredAfterTwoMinutesUnlessItReturns() {
        RealtimeConnectionState core = core("proxy-instance");
        RealtimeConnectionState member = member("lobby-key", "lobby");
        hub.accept(core, moderation("e1", 1));
        hub.onClosed(new RealtimeConnectionClosedEvent(core));
        outbound.sent.clear();

        clock.advance(Duration.ofSeconds(119));
        hub.sweep();
        assertThat(outbound.to(member.getConnectionId())).isEmpty();
        clock.advance(Duration.ofSeconds(2));
        hub.sweep();

        assertThat(only(member, PayloadCase.MODERATION_STATE).getModerationState().getRetired()).isTrue();
    }

    @Test
    void capturesGoOnlyToTheNamedMemberAndEndWhenItLeavesOrTimesOut() {
        RealtimeConnectionState core = core("proxy-instance");
        RealtimeConnectionState member = member("lobby-key", "lobby");

        hub.accept(core, capture("c1", "survival"));
        assertThat(only(core, PayloadCase.REPLAY_CAPTURE_RESULT).getReplayCaptureResult().getOutcome())
            .isEqualTo(ReplayCaptureOutcome.REPLAY_CAPTURE_OUTCOME_NO_MEMBER);

        outbound.sent.clear();
        hub.accept(core, capture("c2", "LOBBY"));
        assertThat(only(member, PayloadCase.REPLAY_CAPTURE_REQUEST).getReplayCaptureRequest().getRequesterInstanceId())
            .isEqualTo("proxy-instance");
        hub.accept(member, RealtimeEnvelope.newBuilder().setReplayCaptureResult(ReplayCaptureResult.newBuilder()
            .setRequestId("c2").setOutcome(ReplayCaptureOutcome.REPLAY_CAPTURE_OUTCOME_OK).setReplayId("replay-1")).build());
        assertThat(only(core, PayloadCase.REPLAY_CAPTURE_RESULT).getReplayCaptureResult().getReplayId()).isEqualTo("replay-1");

        outbound.sent.clear();
        clock.advance(Duration.ofSeconds(1));
        hub.accept(core, capture("c3", "lobby"));
        clock.advance(Duration.ofMinutes(10).plusSeconds(1));
        hub.sweep();
        assertThat(only(core, PayloadCase.REPLAY_CAPTURE_RESULT).getReplayCaptureResult().getOutcome())
            .isEqualTo(ReplayCaptureOutcome.REPLAY_CAPTURE_OUTCOME_TIMED_OUT);

        outbound.sent.clear();
        clock.advance(Duration.ofSeconds(1));
        hub.accept(core, capture("c4", "lobby"));
        hub.onClosed(new RealtimeConnectionClosedEvent(member));
        assertThat(only(core, PayloadCase.REPLAY_CAPTURE_RESULT).getReplayCaptureResult().getOutcome())
            .isEqualTo(ReplayCaptureOutcome.REPLAY_CAPTURE_OUTCOME_MEMBER_DISCONNECTED);
    }

    @Test
    void replayOffersOfManyReportMenusLeaveTheCapturesOfTheSameSecondAlone() {
        RealtimeConnectionState core = core("proxy-instance");
        RealtimeConnectionState member = member("lobby-key", "lobby");
        outbound.sent.clear();

        for (int menu = 0; menu < NetworkLimits.REPLAY_STATUS_QUERIES_PER_SECOND; menu++) {
            hub.accept(core, replayStatus("status-" + menu, "lobby"));
        }
        assertThat(sentTo(member)).hasSize(NetworkLimits.REPLAY_STATUS_QUERIES_PER_SECOND);
        hub.accept(core, replayStatus("one-more", "lobby"));
        assertThat(only(core, PayloadCase.REPLAY_CAPTURE_RESULT).getReplayCaptureResult().getOutcome())
            .isEqualTo(ReplayCaptureOutcome.REPLAY_CAPTURE_OUTCOME_ERROR);

        outbound.sent.clear();
        hub.accept(core, capture("c1", "lobby"));
        assertThat(only(member, PayloadCase.REPLAY_CAPTURE_REQUEST).getReplayCaptureRequest().getRequestId()).isEqualTo("c1");
        assertThat(outbound.to(core.getConnectionId())).isEmpty();
    }

    @Test
    void aReplayStatusQueryIsAnsweredByItsMemberOrTimesOutWithinSeconds() {
        RealtimeConnectionState core = core("proxy-instance");
        RealtimeConnectionState member = member("lobby-key", "lobby");
        outbound.sent.clear();

        hub.accept(core, replayStatus("s1", "lobby"));
        hub.accept(member, RealtimeEnvelope.newBuilder().setReplayCaptureResult(ReplayCaptureResult.newBuilder()
            .setRequestId("s1").setOutcome(ReplayCaptureOutcome.REPLAY_CAPTURE_OUTCOME_OK)).build());
        assertThat(only(core, PayloadCase.REPLAY_CAPTURE_RESULT).getReplayCaptureResult().getOutcome())
            .isEqualTo(ReplayCaptureOutcome.REPLAY_CAPTURE_OUTCOME_OK);

        outbound.sent.clear();
        hub.accept(core, replayStatus("s2", "lobby"));
        clock.advance(NetworkLimits.REPLAY_STATUS_DEADLINE);
        hub.sweep();
        ReplayCaptureResult unanswered = only(core, PayloadCase.REPLAY_CAPTURE_RESULT).getReplayCaptureResult();
        assertThat(unanswered.getRequestId()).isEqualTo("s2");
        assertThat(unanswered.getOutcome()).isEqualTo(ReplayCaptureOutcome.REPLAY_CAPTURE_OUTCOME_TIMED_OUT);
    }

    @Test
    void statWipesFromACoreReachEveryMemberAndNeverAnotherCore() {
        RealtimeConnectionState core = core("proxy-a");
        RealtimeConnectionState otherCore = core("proxy-b");
        RealtimeConnectionState member = member("lobby-key", "lobby");
        outbound.sent.clear();

        hub.accept(core, RealtimeEnvelope.newBuilder().setStatWipePush(StatWipePushEvent.newBuilder()
            .addStatWipes(SyncPendingStatWipe.newBuilder().setMinecraftUuid(TARGET).setUsername("Steve").setPunishmentId("p1")))
            .build());

        assertThat(only(member, PayloadCase.STAT_WIPE_PUSH).getStatWipePush().getStatWipesCount()).isEqualTo(1);
        assertThat(outbound.to(otherCore.getConnectionId())).isEmpty();
        assertThat(hub.accept(member, RealtimeEnvelope.newBuilder().setStatWipePush(StatWipePushEvent.getDefaultInstance()).build()))
            .isEqualTo(NetworkHub.Disposition.FORBIDDEN);
    }

    @Test
    void aStatWipeIsSettledOnlyOnceEveryMemberItReachedAcknowledgedIt() {
        when(serverKeys.findById("survival-key")).thenReturn(Optional.of(key(false)));
        RealtimeConnectionState core = core("proxy-a");
        member("lobby-key", "lobby");
        member("survival-key", "survival");

        hub.accept(core, RealtimeEnvelope.newBuilder().setStatWipePush(StatWipePushEvent.newBuilder()
            .addStatWipes(SyncPendingStatWipe.newBuilder().setMinecraftUuid(TARGET).setUsername("Steve").setPunishmentId("p1")))
            .build());

        assertThat(statWipeDeliveries.settledBy("p1", "survival")).isFalse();
        assertThat(statWipeDeliveries.settledBy("p1", "Lobby")).isTrue();
        assertThat(statWipeDeliveries.settledBy("p2", "lobby")).isTrue();
    }

    @Test
    void revokingAKeyClosesItsSessionsAndAKeyRevokedDuringTheHandshakeIsRefused() {
        RealtimeConnectionState member = member("lobby-key", "lobby");

        hub.revoke(key(false));
        assertThat(outbound.closed).containsExactly(member.getConnectionId());

        when(serverKeys.findById("gone-key")).thenReturn(Optional.empty());
        assertThat(hub.admit(socket(), unauthenticated(), principal(ServerRole.SERVER_ROLE_MEMBER,
            MinecraftCredential.serverKey(ServerKeyScope.BEHIND_PROXY, "gone-key", "gone"), "gone-instance", "gone")))
            .isEqualTo(NetworkHub.Admission.KEY_REVOKED);
        assertThat(registry.sessions()).extracting(LiveNetworkSession::instanceId).doesNotContain("gone-instance");
    }

    @Test
    void replacingTheInstanceKeyClosesOnlyTheSessionsThatUseIt() {
        RealtimeConnectionState instanceCore = core("proxy-instance");
        RealtimeConnectionState internalCore = join(principal(ServerRole.SERVER_ROLE_CORE, MinecraftCredential.internalKey(),
            "embedded-instance", "Embedded"));
        RealtimeConnectionState member = member("lobby-key", "lobby");

        hub.revokeInstanceKey();

        assertThat(outbound.closedWith).containsExactly(new RecordingOutbound.Ended(instanceCore.getConnectionId(),
            RealtimeCloseCode.REALTIME_CLOSE_CODE_AUTHENTICATION_FAILED.getNumber()));
        assertThat(outbound.closed).doesNotContain(internalCore.getConnectionId(), member.getConnectionId());
    }

    @Test
    void theRosterListsMembersForCores() {
        RealtimeConnectionState core = core("proxy-instance");
        member("lobby-key", "lobby");
        outbound.sent.clear();

        hub.publishRosterIfChanged();

        assertThat(only(core, PayloadCase.NETWORK_ROSTER).getNetworkRoster().getMembersList())
            .singleElement().satisfies(entry -> assertThat(entry.getName()).isEqualTo("lobby"));
        assertThat(registry.connectedKeyIds()).containsExactly("lobby-key");
    }

    @Test
    void aReplayRequestWithoutAnActionIsRefusedBeforeItReachesAMember() {
        RealtimeConnectionState core = core("proxy-instance");
        RealtimeConnectionState member = member("lobby-key", "lobby");
        outbound.sent.clear();

        hub.accept(core, RealtimeEnvelope.newBuilder().setReplayCaptureRequest(ReplayCaptureRequest.newBuilder()
            .setRequestId("r1").setTargetUuid(TARGET).setTargetName("Steve").setExpectedServer("lobby")).build());

        assertThat(only(core, PayloadCase.REPLAY_CAPTURE_RESULT).getReplayCaptureResult().getOutcome())
            .isEqualTo(ReplayCaptureOutcome.REPLAY_CAPTURE_OUTCOME_ERROR);
        assertThat(outbound.to(member.getConnectionId())).isEmpty();
    }

    @Test
    void theHubTurnsTheSharedEnvelopesIntoExactlyTheBytesThePluginsTestAgainst() {
        RealtimeConnectionState core = core(NetworkEnvelopeFixtures.CORE_INSTANCE);
        RealtimeConnectionState member = member("lobby-key", NetworkEnvelopeFixtures.MEMBER_NAME);
        outbound.sent.clear();

        accept(member, NetworkEnvelopeFixtures.MEMBER_HOSTED_PLAYERS);
        accept(core, NetworkEnvelopeFixtures.CORE_HOSTED_PLAYERS);
        accept(core, NetworkEnvelopeFixtures.CORE_MODERATION_STATE);
        accept(member, NetworkEnvelopeFixtures.MEMBER_ACTION);
        accept(core, NetworkEnvelopeFixtures.CORE_ACTION_RESULT);
        accept(core, NetworkEnvelopeFixtures.CORE_CAPTURE_REQUEST);
        accept(member, NetworkEnvelopeFixtures.MEMBER_CAPTURE_RESULT);
        accept(core, NetworkEnvelopeFixtures.CORE_RECORD_REQUEST);
        accept(member, NetworkEnvelopeFixtures.MEMBER_RECORDING_RESULT);
        accept(core, NetworkEnvelopeFixtures.CORE_STAT_WIPES);
        hub.publishRosterIfChanged();

        assertThat(outbound.to(core.getConnectionId())).extracting(RealtimeEnvelope::toByteArray).containsExactly(
            NetworkEnvelopeFixtures.CORE_MEMBER_ACTION.bytes(),
            NetworkEnvelopeFixtures.CORE_CAPTURE_RESULT.bytes(),
            NetworkEnvelopeFixtures.CORE_RECORDING_RESULT.bytes(),
            NetworkEnvelopeFixtures.CORE_ROSTER.bytes());
        assertThat(outbound.to(member.getConnectionId())).extracting(RealtimeEnvelope::toByteArray).containsExactly(
            NetworkEnvelopeFixtures.MEMBER_MODERATION_STATE.bytes(),
            NetworkEnvelopeFixtures.MEMBER_ACTION_RESULT.bytes(),
            NetworkEnvelopeFixtures.MEMBER_CAPTURE_REQUEST.bytes(),
            NetworkEnvelopeFixtures.MEMBER_RECORD_REQUEST.bytes(),
            NetworkEnvelopeFixtures.MEMBER_STAT_WIPES.bytes());
    }

    @Test
    void theHubRelaysTheSharedVoiceCaptureBytesBothSidesTestAgainst() {
        RealtimeConnectionState core = voiceCore(NetworkEnvelopeFixtures.CORE_INSTANCE);
        RealtimeConnectionState member = voiceMember("lobby-key", NetworkEnvelopeFixtures.MEMBER_NAME);
        outbound.sent.clear();

        accept(core, NetworkEnvelopeFixtures.CORE_VOICE_CAPTURE_REQUEST);
        captures.claim(MediaKind.VOICE, NetworkEnvelopeFixtures.VOICE_REQUEST_ID, NetworkEnvelopeFixtures.MEMBER_NAME,
            NetworkEnvelopeFixtures.TARGET).ifPresent(grant -> captures.recordMedia(grant, NetworkEnvelopeFixtures.VOICE_CLIP_ID));
        accept(member, NetworkEnvelopeFixtures.MEMBER_VOICE_CAPTURE_RESULT);
        accept(core, NetworkEnvelopeFixtures.CORE_VOICE_OFFER_QUERY);
        accept(member, NetworkEnvelopeFixtures.MEMBER_VOICE_OFFER_ANSWER);
        accept(core, NetworkEnvelopeFixtures.CORE_VOICE_BUFFER_QUERY);
        accept(member, NetworkEnvelopeFixtures.MEMBER_VOICE_BUFFER_ANSWER);
        accept(core, NetworkEnvelopeFixtures.CORE_VOICE_BUFFER_RANK);

        assertThat(outbound.to(core.getConnectionId())).extracting(RealtimeEnvelope::toByteArray).containsExactly(
            NetworkEnvelopeFixtures.CORE_VOICE_CAPTURE_RESULT.bytes(),
            NetworkEnvelopeFixtures.CORE_VOICE_OFFER_ANSWER.bytes(),
            NetworkEnvelopeFixtures.CORE_VOICE_BUFFER_ANSWER.bytes());
        assertThat(outbound.to(member.getConnectionId())).extracting(RealtimeEnvelope::toByteArray).containsExactly(
            NetworkEnvelopeFixtures.MEMBER_VOICE_CAPTURE_REQUEST.bytes(),
            NetworkEnvelopeFixtures.MEMBER_VOICE_OFFER_QUERY.bytes(),
            NetworkEnvelopeFixtures.MEMBER_VOICE_BUFFER_QUERY.bytes(),
            NetworkEnvelopeFixtures.MEMBER_VOICE_BUFFER_RANK.bytes());
    }

    @Test
    void aMemberCannotAnswerAVoiceCaptureWithAClipItWasNotGranted() {
        RealtimeConnectionState core = voiceCore(NetworkEnvelopeFixtures.CORE_INSTANCE);
        RealtimeConnectionState member = voiceMember("lobby-key", NetworkEnvelopeFixtures.MEMBER_NAME);
        RealtimeConnectionState other = voiceMember("survival-key", "survival");
        accept(core, NetworkEnvelopeFixtures.CORE_VOICE_CAPTURE_REQUEST);
        hub.accept(core, RealtimeEnvelope.newBuilder().setVoiceCaptureRequest(NetworkEnvelopeFixtures.CORE_VOICE_CAPTURE_REQUEST
            .envelope().getVoiceCaptureRequest().toBuilder().setRequestId("voice-2").setExpectedServer("survival")).build());
        captures.claim(MediaKind.VOICE, "voice-2", "survival", NetworkEnvelopeFixtures.TARGET)
            .ifPresent(grant -> captures.recordMedia(grant, NetworkEnvelopeFixtures.VOICE_CLIP_ID));
        outbound.sent.clear();

        accept(member, NetworkEnvelopeFixtures.MEMBER_VOICE_CAPTURE_RESULT);

        VoiceCaptureResult relayed = only(core, PayloadCase.VOICE_CAPTURE_RESULT).getVoiceCaptureResult();
        assertThat(relayed.getOutcome()).isEqualTo(VoiceCaptureOutcome.VOICE_CAPTURE_OUTCOME_FAILED);
        assertThat(relayed.hasClipId()).isFalse();
        assertThat(outbound.to(other.getConnectionId())).isEmpty();
    }

    @Test
    void twoReportsInTheSameSecondBothReachEveryServerAndAReplayStillGoesThrough() {
        RealtimeConnectionState core = voiceCore(NetworkEnvelopeFixtures.CORE_INSTANCE);
        List<RealtimeConnectionState> members = new ArrayList<>();
        for (int index = 0; index < VoiceCaptureLimits.CLIPS_PER_TICKET; index++) {
            members.add(voiceMember("key-" + index, "server-" + index));
        }
        outbound.sent.clear();

        for (int report = 0; report < 2; report++) {
            for (int index = 0; index < members.size(); index++) {
                hub.accept(core, RealtimeEnvelope.newBuilder().setVoiceCaptureRequest(NetworkEnvelopeFixtures.CORE_VOICE_CAPTURE_REQUEST
                    .envelope().getVoiceCaptureRequest().toBuilder().setRequestId("voice-" + report + "-" + index)
                    .setExpectedServer("server-" + index)).build());
            }
        }

        for (RealtimeConnectionState member : members) {
            assertThat(outbound.to(member.getConnectionId())).extracting(RealtimeEnvelope::getPayloadCase)
                .containsExactly(PayloadCase.VOICE_CAPTURE_REQUEST, PayloadCase.VOICE_CAPTURE_REQUEST);
        }
        assertThat(outbound.to(core.getConnectionId())).isEmpty();
        hub.accept(core, NetworkEnvelopeFixtures.CORE_CAPTURE_REQUEST.envelope());
        assertThat(only(core, PayloadCase.REPLAY_CAPTURE_RESULT).getReplayCaptureResult().getOutcome())
            .isEqualTo(ReplayCaptureOutcome.REPLAY_CAPTURE_OUTCOME_NO_MEMBER);
    }

    @Test
    void theHubTurnsTheSharedVoiceEnvelopesIntoTheRosterBytesTheMembersTestAgainst() {
        RealtimeConnectionState core = voiceCore(NetworkEnvelopeFixtures.CORE_INSTANCE);
        RealtimeConnectionState member = voiceMember("lobby-key", NetworkEnvelopeFixtures.MEMBER_NAME);
        outbound.sent.clear();

        accept(core, NetworkEnvelopeFixtures.CORE_HOSTED_PLAYERS);
        accept(core, NetworkEnvelopeFixtures.CORE_HOSTED_PLACEMENTS);
        accept(core, NetworkEnvelopeFixtures.CORE_VOICE_ROSTER);
        hub.publishVoiceRosters();

        RealtimeEnvelope roster = only(member, PayloadCase.VOICE_MUTE_ROSTER);
        RealtimeEnvelope withFixtureEpoch = roster.toBuilder()
            .setVoiceMuteRoster(roster.getVoiceMuteRoster().toBuilder().setEpoch(NetworkEnvelopeFixtures.VOICE_EPOCH))
            .build();
        assertThat(withFixtureEpoch.toByteArray()).isEqualTo(NetworkEnvelopeFixtures.MEMBER_VOICE_ROSTER.bytes());
    }

    @Test
    void aSecondServerWithTheSameNameReplacesTheFirstAndCapturesReachTheNewest() {
        RealtimeConnectionState core = core("proxy-instance");
        RealtimeConnectionState first = member("lobby-key", "lobby");
        RealtimeConnectionState second = member(MinecraftCredential.serverKey(ServerKeyScope.BEHIND_PROXY, "lobby-key", "lobby"),
            "copied-instance", "lobby");
        RealtimeConnectionState fullCredential = member(MinecraftCredential.instanceKey(), "full-instance", "LOBBY");

        assertThat(outbound.ended).containsExactly(
            new RecordingOutbound.Ended(first.getConnectionId(), RealtimeCloseCode.REALTIME_CLOSE_CODE_SESSION_REPLACED.getNumber()),
            new RecordingOutbound.Ended(second.getConnectionId(), RealtimeCloseCode.REALTIME_CLOSE_CODE_SESSION_REPLACED.getNumber()));
        assertThat(registry.sessions()).extracting(LiveNetworkSession::instanceId).containsExactlyInAnyOrder("proxy-instance",
            "full-instance");

        outbound.sent.clear();
        hub.accept(core, capture("c1", "lobby"));
        assertThat(only(fullCredential, PayloadCase.REPLAY_CAPTURE_REQUEST).getReplayCaptureRequest().getRequestId()).isEqualTo("c1");
        assertThat(outbound.to(first.getConnectionId())).isEmpty();
        assertThat(outbound.to(second.getConnectionId())).isEmpty();
    }

    @Test
    void aReplacementIsAdmittedOnAFullNetworkAndANewNameIsNot() {
        for (int index = 0; index < ServerLimits.MAX_MEMBERS; index++) {
            member(MinecraftCredential.instanceKey(), "instance-" + index, "server-" + index);
        }

        member(MinecraftCredential.instanceKey(), "restarted", "server-0");
        assertThat(hub.admit(socket(), unauthenticated(), principal(ServerRole.SERVER_ROLE_MEMBER, MinecraftCredential.instanceKey(),
            "extra", "server-extra"))).isEqualTo(NetworkHub.Admission.NETWORK_FULL);
    }

    @Test
    void aMemberThatIsAdmittedButNotYetGreetedReceivesNothing() {
        RealtimeConnectionState core = core("proxy-instance");
        RealtimePrincipal principal = principal(ServerRole.SERVER_ROLE_MEMBER,
            MinecraftCredential.serverKey(ServerKeyScope.BEHIND_PROXY, "lobby-key", "lobby"), "lobby-instance", "lobby");
        RealtimeConnectionState waiting = admitted(principal);

        hub.accept(core, moderation("e1", 1));
        hub.accept(core, RealtimeEnvelope.newBuilder().setStatWipePush(StatWipePushEvent.newBuilder()
            .addStatWipes(SyncPendingStatWipe.newBuilder().setMinecraftUuid(TARGET).setUsername("Steve").setPunishmentId("p1")))
            .build());
        hub.accept(core, capture("c1", "lobby"));
        assertThat(outbound.to(waiting.getConnectionId())).isEmpty();
        assertThat(registry.sessions()).extracting(LiveNetworkSession::name).doesNotContain("lobby");

        greet(waiting, principal, Topic.TOPIC_NETWORK_MODERATION, Topic.TOPIC_NETWORK_REPLAY_CAPTURE);
        assertThat(only(waiting, PayloadCase.MODERATION_STATE).getModerationState().getRevision()).isEqualTo(1);
    }

    @Test
    void aRestartedCoreRetiresItsPreviousSnapshotAtOnce() {
        RealtimeConnectionState before = core("proxy-before", "Proxy");
        RealtimeConnectionState otherProxy = core("other-proxy", "Proxy-2");
        RealtimeConnectionState member = member("lobby-key", "lobby");
        hub.accept(before, moderation("e1", 3));
        hub.accept(otherProxy, moderation("e9", 1));
        hub.onClosed(new RealtimeConnectionClosedEvent(before));
        hub.onClosed(new RealtimeConnectionClosedEvent(otherProxy));
        outbound.sent.clear();

        core("proxy-after", "PROXY");

        assertThat(outbound.to(member.getConnectionId())).singleElement().satisfies(envelope -> {
            assertThat(envelope.getModerationState().getSourceInstanceId()).isEqualTo("proxy-before");
            assertThat(envelope.getModerationState().getRetired()).isTrue();
        });
        RealtimeConnectionState late = member(MinecraftCredential.instanceKey(), "survival-instance", "survival");
        assertThat(outbound.to(late.getConnectionId())).extracting(envelope -> envelope.getModerationState().getSourceInstanceId())
            .containsExactly("other-proxy");
    }

    @Test
    void aReconnectingCoreKeepsItsSnapshot() {
        RealtimeConnectionState core = core("proxy-instance");
        RealtimeConnectionState member = member("lobby-key", "lobby");
        hub.accept(core, moderation("e1", 1));
        hub.onClosed(new RealtimeConnectionClosedEvent(core));
        core("proxy-instance");
        outbound.sent.clear();

        clock.advance(Duration.ofMinutes(5));
        hub.sweep();

        assertThat(outbound.to(member.getConnectionId())).isEmpty();
    }

    @Test
    void aMemberReportsOnlyItsPlayerCount() {
        core("proxy-instance");
        RealtimeConnectionState member = member("lobby-key", "lobby");

        assertThat(hub.accept(member, RealtimeEnvelope.newBuilder().setHostedPlayers(HostedPlayersEvent.newBuilder()
            .setSequence(1).setOnlineCount(3)).build())).isEqualTo(NetworkHub.Disposition.HANDLED);
        assertThat(registry.sessions()).filteredOn(session -> session.name().equals("lobby"))
            .extracting(LiveNetworkSession::onlinePlayers).containsExactly(3);
        assertThat(hub.accept(member, RealtimeEnvelope.newBuilder().setHostedPlayers(HostedPlayersEvent.newBuilder()
            .setSequence(2).addJoinedUuids(STAFF).setOnlineCount(4)).build())).isEqualTo(NetworkHub.Disposition.FORBIDDEN);
        assertThat(hub.accept(member, RealtimeEnvelope.newBuilder().setHostedPlayers(HostedPlayersEvent.newBuilder()
            .setSequence(3).addLeftUuids(STAFF).setOnlineCount(2)).build())).isEqualTo(NetworkHub.Disposition.FORBIDDEN);
    }

    @Test
    void aCoreReportsItsLivePlayerCount() {
        RealtimeConnectionState core = core("proxy-instance");

        hub.accept(core, RealtimeEnvelope.newBuilder().setHostedPlayers(HostedPlayersEvent.newBuilder()
            .setReplace(true).setSequence(1).addJoinedUuids(STAFF).addJoinedUuids(TARGET).setOnlineCount(2)).build());
        hub.accept(core, RealtimeEnvelope.newBuilder().setHostedPlayers(HostedPlayersEvent.newBuilder()
            .setSequence(2).addLeftUuids(TARGET).setOnlineCount(1)).build());

        assertThat(registry.sessions()).filteredOn(session -> session.instanceId().equals("proxy-instance"))
            .extracting(LiveNetworkSession::onlinePlayers).containsExactly(1);
    }

    @Test
    void hostedPlayersAreAppliedOnlyWhileTheCoreIsRegistered() {
        ClosingOnLookup closing = new ClosingOnLookup();
        hub = hubOver(closing);
        RealtimeConnectionState core = core("proxy-instance");
        List<String> candidates = List.of(core.getConnectionId());
        hub.accept(core, hosted(STAFF));
        assertThat(hostedPlayers.coreHosting(STAFF, candidates)).contains(core.getConnectionId());

        closing.closeOnNextLookup(() -> hub.onClosed(new RealtimeConnectionClosedEvent(core)));
        hub.accept(core, hosted(STAFF));

        assertThat(hostedPlayers.coreHosting(STAFF, candidates)).isEmpty();
    }

    @Test
    void aSnapshotFromACoreThatClosesMeanwhileIsNeitherCachedNorBroadcast() {
        ClosingOnLookup closing = new ClosingOnLookup();
        hub = hubOver(closing);
        RealtimeConnectionState core = core("proxy-instance");
        member("lobby-key", "lobby");
        outbound.sent.clear();

        closing.closeOnNextLookup(() -> hub.onClosed(new RealtimeConnectionClosedEvent(core)));
        hub.accept(core, moderation("e1", 1));

        assertThat(outbound.sent).isEmpty();
        RealtimeConnectionState late = member(MinecraftCredential.instanceKey(), "survival-instance", "survival");
        assertThat(outbound.to(late.getConnectionId())).extracting(RealtimeEnvelope::getPayloadCase)
            .doesNotContain(PayloadCase.MODERATION_STATE);
    }

    @Test
    void aCoreThatClosesWhileItIsWelcomedLeavesItsReturningSnapshotRetiring() {
        ClosingOnLookup closing = new ClosingOnLookup();
        hub = hubOver(closing);
        RealtimeConnectionState first = core("proxy-instance");
        RealtimeConnectionState member = member("lobby-key", "lobby");
        hub.accept(first, moderation("e1", 1));
        hub.onClosed(new RealtimeConnectionClosedEvent(first));

        RealtimePrincipal returning = principal(ServerRole.SERVER_ROLE_CORE, MinecraftCredential.instanceKey(), "proxy-instance",
            "Proxy");
        RealtimeConnectionState second = admitted(returning);
        closing.closeOnNextLookup(() -> hub.onClosed(new RealtimeConnectionClosedEvent(second)));
        greet(second, returning, Topic.TOPIC_NETWORK_ROSTER);
        outbound.sent.clear();

        clock.advance(NetworkLimits.RETIRE_AFTER.plusSeconds(1));
        hub.sweep();

        assertThat(only(member, PayloadCase.MODERATION_STATE).getModerationState().getRetired()).isTrue();
    }

    @Test
    void statWipePushesAboveTheRateOrEntryLimitReachNoMember() {
        RealtimeConnectionState core = core("proxy-instance");
        RealtimeConnectionState member = member("lobby-key", "lobby");
        outbound.sent.clear();

        for (int push = 0; push < NetworkLimits.STAT_WIPE_PUSH_BURST + 3; push++) {
            hub.accept(core, statWipes(1));
        }
        assertThat(outbound.to(member.getConnectionId())).hasSize(NetworkLimits.STAT_WIPE_PUSH_BURST);

        outbound.sent.clear();
        clock.advance(Duration.ofSeconds(1));
        hub.accept(core, statWipes(101));
        assertThat(outbound.to(member.getConnectionId())).isEmpty();

        hub.accept(core, statWipes(100));
        assertThat(only(member, PayloadCase.STAT_WIPE_PUSH).getStatWipePush().getStatWipesCount()).isEqualTo(100);
    }

    @Test
    void twentyLoginsWithADueWipeInOneSecondAllReachTheMembers() {
        RealtimeConnectionState core = core("proxy-instance");
        RealtimeConnectionState member = member("lobby-key", "lobby");
        outbound.sent.clear();

        for (int login = 0; login < 20; login++) {
            hub.accept(core, statWipes(1));
        }

        assertThat(sentTo(member)).hasSize(20).containsOnly(PayloadCase.STAT_WIPE_PUSH);
    }

    @Test
    void aServerThatClosedBeforeItsAdmissionIsNotKept() {
        WebSocketSession closed = mock(WebSocketSession.class);
        RealtimeConnectionState state = unauthenticated();

        assertThat(hub.admit(closed, state, principal(ServerRole.SERVER_ROLE_CORE, MinecraftCredential.instanceKey(),
            "proxy-instance", "Proxy"))).isEqualTo(NetworkHub.Admission.CLOSED);

        assertThat(registry.get(state.getConnectionId())).isEmpty();
        assertThat(outbound.sent).isEmpty();
    }

    @Test
    void aClosedServerDoesNotReplaceTheConnectedOneWithItsName() {
        RealtimeConnectionState member = member("lobby-key", "lobby");

        assertThat(hub.admit(mock(WebSocketSession.class), unauthenticated(), principal(ServerRole.SERVER_ROLE_MEMBER,
            MinecraftCredential.serverKey(ServerKeyScope.BEHIND_PROXY, "lobby-key", "lobby"), "copied-instance", "lobby")))
            .isEqualTo(NetworkHub.Admission.CLOSED);

        assertThat(outbound.ended).isEmpty();
        assertThat(registry.get(member.getConnectionId())).isPresent();
    }

    @Test
    void withTwoProxiesAProxyCommandReachesNeither() {
        RealtimeConnectionState first = core("proxy-a", "Proxy-A");
        RealtimeConnectionState second = core("proxy-b", "Proxy-B");
        when(serverKeys.findById("lobby-key")).thenReturn(Optional.of(key(true)));
        RealtimeConnectionState member = member("lobby-key", "lobby");

        hub.accept(member, proxyCommand("p1"));

        assertThat(only(member, PayloadCase.MEMBER_ACTION_RESULT).getMemberActionResult().getStatus())
            .isEqualTo(MemberActionStatus.MEMBER_ACTION_STATUS_NO_CORE);
        assertThat(sentTo(first)).doesNotContain(PayloadCase.MEMBER_ACTION);
        assertThat(sentTo(second)).doesNotContain(PayloadCase.MEMBER_ACTION);
    }

    @Test
    void aReplayCaptureThatCannotBeSentIsAnsweredAtOnceAndOnlyOnce() {
        RealtimeConnectionState core = core("proxy-instance");
        RealtimeConnectionState member = member("lobby-key", "lobby");
        outbound.sent.clear();
        outbound.refuse(member.getConnectionId());

        hub.accept(core, capture("c1", "lobby"));
        hub.accept(core, capture("c1", "lobby"));
        hub.onClosed(new RealtimeConnectionClosedEvent(member));

        assertThat(outbound.to(core.getConnectionId())).extracting(answer -> answer.getReplayCaptureResult().getOutcome())
            .containsExactly(ReplayCaptureOutcome.REPLAY_CAPTURE_OUTCOME_MEMBER_DISCONNECTED,
                ReplayCaptureOutcome.REPLAY_CAPTURE_OUTCOME_MEMBER_DISCONNECTED);
    }

    @Test
    void aVoiceCaptureThatCannotBeSentIsAnsweredAtOnceAndOnlyOnce() {
        RealtimeConnectionState core = voiceCore("proxy-instance");
        RealtimeConnectionState member = voiceMember("lobby-key", "lobby");
        outbound.sent.clear();
        outbound.refuse(member.getConnectionId());

        hub.accept(core, voiceCapture("v1", "lobby"));
        hub.accept(core, voiceCapture("v1", "lobby"));
        hub.onClosed(new RealtimeConnectionClosedEvent(member));

        assertThat(outbound.to(core.getConnectionId())).extracting(answer -> answer.getVoiceCaptureResult().getOutcome())
            .containsExactly(VoiceCaptureOutcome.VOICE_CAPTURE_OUTCOME_NO_SERVER_CONNECTED,
                VoiceCaptureOutcome.VOICE_CAPTURE_OUTCOME_NO_SERVER_CONNECTED);
    }

    @Test
    void aBackendVoiceCaptureThatCannotBeSentIsNotPromisedAndHoldsNoSlot() {
        RealtimeConnectionState core = voiceCore("proxy-instance");
        RealtimeConnectionState member = voiceMember("lobby-key", "lobby");
        hub.accept(core, placements(placement(TARGET, "lobby")));
        BackendVoiceCapture capture = new BackendVoiceCapture(TARGET, "ticket-9", clock.instant(), false);
        outbound.refuse(member.getConnectionId());

        for (int request = 0; request < NetworkLimits.PENDING_CAPTURES_PER_CORE; request++) {
            assertThat(hub.requestBackendVoiceCapture(capture)).isEmpty();
        }

        outbound.refused.clear();
        assertThat(hub.requestBackendVoiceCapture(capture)).isPresent();
    }

    @Test
    void aMemberActionThatCannotBeSentIsAnsweredAtOnceAndOnlyOnce() {
        RealtimeConnectionState core = core("proxy-instance");
        RealtimeConnectionState member = member("lobby-key", "lobby");
        outbound.sent.clear();
        outbound.refuse(core.getConnectionId());

        hub.accept(member, envelope(action(MemberActionKind.MEMBER_ACTION_KIND_TOGGLE_VANISH, "r1")));
        hub.accept(member, envelope(action(MemberActionKind.MEMBER_ACTION_KIND_TOGGLE_VANISH, "r1")));
        hub.onClosed(new RealtimeConnectionClosedEvent(core));

        assertThat(outbound.to(member.getConnectionId())).extracting(answer -> answer.getMemberActionResult().getStatus())
            .containsExactly(MemberActionStatus.MEMBER_ACTION_STATUS_NO_CORE, MemberActionStatus.MEMBER_ACTION_STATUS_NO_CORE);
    }

    @Test
    void aVoiceQueryThatCannotBeSentIsAnsweredAtOnceAndOnlyOnce() {
        RealtimeConnectionState core = voiceCore("proxy-instance");
        RealtimeConnectionState member = voiceMember("lobby-key", "lobby");
        outbound.sent.clear();
        outbound.refuse(member.getConnectionId());

        hub.accept(core, voiceOffer("o1", "lobby"));
        hub.accept(core, voiceBufferQuery("b1", "lobby"));
        hub.onClosed(new RealtimeConnectionClosedEvent(member));

        assertThat(only(core, PayloadCase.VOICE_OFFER_ANSWER).getVoiceOfferAnswer())
            .isEqualTo(VoiceOfferAnswer.newBuilder().setRequestId("o1").setHeard(false).build());
        assertThat(only(core, PayloadCase.VOICE_BUFFER_ANSWER).getVoiceBufferAnswer())
            .isEqualTo(VoiceBufferAnswer.newBuilder().setRequestId("b1")
                .setStatus(VoiceBufferStatus.VOICE_BUFFER_STATUS_NOT_BUFFERED).build());
    }

    @Test
    void aStandaloneServerConnectedFirstDoesNotHoldBackTheVoiceMutesOfTheNetwork() {
        standaloneCore("paper-instance");
        RealtimeConnectionState lobby = voiceMember("lobby-key", "lobby");
        hub.publishVoiceRosters();
        assertThat(sentTo(lobby)).doesNotContain(PayloadCase.VOICE_MUTE_ROSTER);

        assertANewAndALiftedMuteReach(lobby, voiceCore("proxy-instance"));
    }

    @Test
    void aStandaloneServerConnectedLastDoesNotHoldBackTheVoiceMutesOfTheNetwork() {
        RealtimeConnectionState proxy = voiceCore("proxy-instance");
        RealtimeConnectionState lobby = voiceMember("lobby-key", "lobby");
        RealtimeConnectionState paper = standaloneCore("paper-instance");
        hub.accept(paper, hosted(STAFF));

        assertANewAndALiftedMuteReach(lobby, proxy);
    }

    private void assertANewAndALiftedMuteReach(RealtimeConnectionState lobby, RealtimeConnectionState proxy) {
        hub.accept(proxy, placements(placement(TARGET, "lobby")));
        hub.accept(proxy, voiceRoster("e1", 1, 0, 1, permanentMute(TARGET)));
        hub.publishVoiceRosters();
        assertThat(only(lobby, PayloadCase.VOICE_MUTE_ROSTER).getVoiceMuteRoster().getEntriesList())
            .extracting(VoiceMuteEntry::getMinecraftUuid).containsExactly(TARGET);
        outbound.sent.clear();

        hub.accept(proxy, voiceRoster("e1", 2, 0, 1));
        hub.publishVoiceRosters();
        assertThat(only(lobby, PayloadCase.VOICE_MUTE_ROSTER).getVoiceMuteRoster().getEntriesList()).isEmpty();
    }

    @Test
    void onlyACoreReportsItsProxyServersAndTheyEndWithItsSession() {
        RealtimeConnectionState core = core(NetworkEnvelopeFixtures.CORE_INSTANCE);
        RealtimeConnectionState member = member("lobby-key", "lobby");

        accept(core, NetworkEnvelopeFixtures.CORE_PROXY_SERVERS);
        assertThat(proxyServersOf(NetworkEnvelopeFixtures.CORE_INSTANCE))
            .containsExactly(new ProxyServer(NetworkEnvelopeFixtures.MEMBER_NAME, NetworkEnvelopeFixtures.MEMBER_ADDRESS));

        assertThat(hub.accept(member, NetworkEnvelopeFixtures.CORE_PROXY_SERVERS.envelope())).isEqualTo(NetworkHub.Disposition.FORBIDDEN);
        assertThat(proxyServersOf("lobby-instance")).isEmpty();

        clock.advance(Duration.ofSeconds(1));
        hub.accept(core, RealtimeEnvelope.newBuilder().setProxyServers(ProxyServersEvent.newBuilder()
            .addServers(ProxiedServer.newBuilder().setName("not a key name").setAddress("10.0.0.3:25565"))).build());
        assertThat(proxyServersOf(NetworkEnvelopeFixtures.CORE_INSTANCE)).hasSize(1);

        hub.onClosed(new RealtimeConnectionClosedEvent(core));
        assertThat(registry.sessions()).extracting(LiveNetworkSession::instanceId).doesNotContain(NetworkEnvelopeFixtures.CORE_INSTANCE);
    }

    @Test
    void everyPluginSubscribedToFeatureSettingsGetsThemAtWelcomeAndOnEachChange() {
        RealtimeConnectionState core = join(principal(ServerRole.SERVER_ROLE_CORE, MinecraftCredential.instanceKey(), "paper", "Paper"),
            Topic.TOPIC_MINECRAFT_FEATURE_SETTINGS);
        RealtimeConnectionState member = join(principal(ServerRole.SERVER_ROLE_MEMBER,
                MinecraftCredential.serverKey(ServerKeyScope.BEHIND_PROXY, "lobby-key", "lobby"), "lobby-instance", "lobby"),
            Topic.TOPIC_MINECRAFT_FEATURE_SETTINGS);
        RealtimeConnectionState older = core("old-plugin");

        assertThat(only(core, PayloadCase.FEATURE_SETTINGS).getFeatureSettings().getVersion()).isZero();
        assertThat(only(member, PayloadCase.FEATURE_SETTINGS).getFeatureSettings().getVersion()).isZero();
        outbound.sent.clear();

        hub.onFeatureSettingsChanged(new FeatureSettingsChanged(FeatureSettingsEvent.newBuilder().setVersion(4)
            .setReplays(ReplaySettings.newBuilder().setEnabled(true)).build()));

        assertThat(only(core, PayloadCase.FEATURE_SETTINGS).getFeatureSettings().getReplays().getEnabled()).isTrue();
        assertThat(only(member, PayloadCase.FEATURE_SETTINGS).getFeatureSettings().getVersion()).isEqualTo(4);
        assertThat(outbound.to(older.getConnectionId())).extracting(RealtimeEnvelope::getPayloadCase)
            .doesNotContain(PayloadCase.FEATURE_SETTINGS);
    }

    @Test
    void featureSettingsReplaceTheUnsentOnesInsteadOfQueueing() {
        RealtimeConnectionState core = join(principal(ServerRole.SERVER_ROLE_CORE, MinecraftCredential.instanceKey(), "paper", "Paper"),
            Topic.TOPIC_MINECRAFT_FEATURE_SETTINGS);
        outbound.sent.clear();

        hub.onFeatureSettingsChanged(new FeatureSettingsChanged(replaySettingsAt(5)));

        assertThat(outbound.sent).filteredOn(sent -> sent.connectionId().equals(core.getConnectionId()))
            .extracting(RecordingOutbound.Sent::slot).containsExactly("feature-settings");
    }

    @Test
    void everyPluginSubscribedToServerUpdatesGetsTheTargetAtWelcomeAndOnEachChange() {
        RealtimeConnectionState core = join(principal(ServerRole.SERVER_ROLE_CORE, MinecraftCredential.instanceKey(), "paper", "Paper"),
            Topic.TOPIC_MINECRAFT_SERVER_UPDATE);
        RealtimeConnectionState member = memberFollowingUpdates();
        RealtimeConnectionState older = core("old-plugin");
        assertThat(only(core, PayloadCase.SERVER_UPDATE_TARGET).getServerUpdateTarget())
            .isEqualTo(ServerUpdateTarget.newBuilder().setVersion("3.0.0").setInstall(true).build());
        assertThat(only(member, PayloadCase.SERVER_UPDATE_TARGET).getServerUpdateTarget().getVersion()).isEqualTo("3.0.0");
        outbound.sent.clear();

        pluginTargets.publish(new PluginUpdateTarget(ReleaseVersion.parse("3.1.0"), false, 4));
        pluginTargets.publish(new PluginUpdateTarget(ReleaseVersion.parse("3.1.0"), false, 4));

        ServerUpdateTarget preparing = ServerUpdateTarget.newBuilder().setVersion("3.1.0").setAttempt(4).build();
        assertThat(only(core, PayloadCase.SERVER_UPDATE_TARGET).getServerUpdateTarget()).isEqualTo(preparing);
        assertThat(only(member, PayloadCase.SERVER_UPDATE_TARGET).getServerUpdateTarget()).isEqualTo(preparing);
        assertThat(outbound.sent).extracting(RecordingOutbound.Sent::slot).containsOnly("server-update-target");
        assertThat(outbound.to(older.getConnectionId())).isEmpty();
    }

    @Test
    void anUpdateReportStaysWithItsSessionAndLeavesWithIt() {
        RealtimeConnectionState member = memberFollowingUpdates();

        assertThat(hub.accept(member, updateReport(ServerUpdateReport.newBuilder()
            .setStatus(ServerUpdateStatus.SERVER_UPDATE_STATUS_READY).setVersion("3.1.0")))).isEqualTo(NetworkHub.Disposition.HANDLED);

        assertThat(registry.sessions()).singleElement().extracting(LiveNetworkSession::update)
            .isEqualTo(PluginUpdateReport.of(PluginUpdateStatus.READY, ReleaseVersion.parse("3.1.0")));
        hub.onClosed(new RealtimeConnectionClosedEvent(member));
        assertThat(memberFollowingUpdates()).isNotNull();
        assertThat(registry.sessions()).singleElement().extracting(LiveNetworkSession::update).isNull();
    }

    @Test
    void anUpdateReportIsNeverTrusted() {
        RealtimeConnectionState member = memberFollowingUpdates();

        hub.accept(member, updateReport(ServerUpdateReport.newBuilder().setStatus(ServerUpdateStatus.SERVER_UPDATE_STATUS_READY)
            .setVersion("not a version")));
        hub.accept(member, updateReport(ServerUpdateReport.newBuilder().setStatus(ServerUpdateStatus.SERVER_UPDATE_STATUS_READY)
            .setVersion("3".repeat(65))));
        assertThat(registry.sessions()).singleElement().extracting(LiveNetworkSession::update).isNull();

        hub.accept(member, updateReport(ServerUpdateReport.newBuilder().setStatusValue(77).setVersion("3.1.0").setProblemValue(99)
            .setRequirement(ServerUpdateRequirement.newBuilder().setName("<b>java</b>").setNeeded("25 or\nnewer"))));

        assertThat(registry.sessions()).singleElement().extracting(LiveNetworkSession::update).isEqualTo(new PluginUpdateReport(
            PluginUpdateStatus.OTHER, ReleaseVersion.parse("3.1.0"), PluginUpdateProblem.OTHER,
            new UnmetRequirement("_b>java__b>", "25_or_newer", null)));
    }

    private RealtimeConnectionState memberFollowingUpdates() {
        return join(principal(ServerRole.SERVER_ROLE_MEMBER, MinecraftCredential.serverKey(ServerKeyScope.BEHIND_PROXY, "lobby-key",
            "lobby"), "lobby-instance", "lobby"), Topic.TOPIC_MINECRAFT_SERVER_UPDATE);
    }

    private static RealtimeEnvelope updateReport(ServerUpdateReport.Builder report) {
        return RealtimeEnvelope.newBuilder().setServerUpdateReport(report).build();
    }

    @Test
    void aServerWelcomedAfterAChangeNeverGetsOlderSettingsThanTheChange() {
        hub.onFeatureSettingsChanged(new FeatureSettingsChanged(replaySettingsAt(4)));

        RealtimeConnectionState core = join(principal(ServerRole.SERVER_ROLE_CORE, MinecraftCredential.instanceKey(), "paper", "Paper"),
            Topic.TOPIC_MINECRAFT_FEATURE_SETTINGS);

        assertThat(only(core, PayloadCase.FEATURE_SETTINGS).getFeatureSettings().getVersion()).isEqualTo(4);
    }

    @Test
    void aServerIsWelcomedEvenWhenTheFeatureSettingsCannotBeRead() {
        hub = hubOver(registry, new CaptureRequests(clock), () -> {
            throw new IllegalStateException("settings unavailable");
        });

        RealtimeConnectionState core = join(principal(ServerRole.SERVER_ROLE_CORE, MinecraftCredential.instanceKey(), "paper", "Paper"),
            Topic.TOPIC_MINECRAFT_FEATURE_SETTINGS, Topic.TOPIC_NETWORK_ROSTER);

        assertThat(outbound.to(core.getConnectionId())).extracting(RealtimeEnvelope::getPayloadCase)
            .contains(PayloadCase.NETWORK_ROSTER)
            .doesNotContain(PayloadCase.FEATURE_SETTINGS);
    }

    @Test
    void aServerWhoseSettingsReadFailsGetsTheLastKnownOnes() {
        hub = hubOver(registry, new CaptureRequests(clock), () -> {
            throw new IllegalStateException("settings unavailable");
        });
        hub.onFeatureSettingsChanged(new FeatureSettingsChanged(replaySettingsAt(7)));

        RealtimeConnectionState core = join(principal(ServerRole.SERVER_ROLE_CORE, MinecraftCredential.instanceKey(), "paper", "Paper"),
            Topic.TOPIC_MINECRAFT_FEATURE_SETTINGS);

        assertThat(only(core, PayloadCase.FEATURE_SETTINGS).getFeatureSettings().getVersion()).isEqualTo(7);
    }

    @Test
    void aServerReportsItsFeatureStatusAndInvalidReportsAreIgnored() {
        RealtimeConnectionState member = member("lobby-key", "lobby");
        ServerFeatureStatus status = ServerFeatureStatus.newBuilder().setReplaysSupported(true).setReplaysActive(true)
            .addDetectedAnticheats("GrimAC").setReplayMemoryBudgetMb(48).build();

        assertThat(hub.accept(member, RealtimeEnvelope.newBuilder().setFeatureStatus(status).build()))
            .isEqualTo(NetworkHub.Disposition.HANDLED);
        clock.advance(Duration.ofSeconds(2));
        hub.accept(member, RealtimeEnvelope.newBuilder().setFeatureStatus(ServerFeatureStatus.newBuilder()
            .addDetectedAnticheats("x".repeat(40))).build());

        assertThat(registry.sessions()).singleElement().extracting(LiveNetworkSession::features)
            .isEqualTo(new FeatureStatus(new FeatureStatus.ServerFeatureFacts(true, true, false, List.of("GrimAC"), 48), null,
                false));
    }

    @Test
    void theLastOfManyQuickFeatureStatusesIsKept() {
        RealtimeConnectionState member = member("lobby-key", "lobby");

        for (int budget = 1; budget <= 100; budget++) {
            hub.accept(member, RealtimeEnvelope.newBuilder().setFeatureStatus(ServerFeatureStatus.newBuilder()
                .setReplaysSupported(true).setReplayMemoryBudgetMb(budget)).build());
        }

        assertThat(registry.sessions()).singleElement().extracting(LiveNetworkSession::features)
            .isEqualTo(new FeatureStatus(new FeatureStatus.ServerFeatureFacts(true, false, false, List.of(), 100), null, false));
    }

    @Test
    void aProxyThatReportsOnlyVoiceHasNoServerFeatureFacts() {
        RealtimeConnectionState core = voiceCore("proxy-instance");
        ServerFeatureStatus status = ServerFeatureStatus.newBuilder().setServerFeaturesAbsent(true)
            .setVoice(VoiceFeatureStatus.newBuilder().setVoiceMutesActive(true)).build();

        hub.accept(core, RealtimeEnvelope.newBuilder().setFeatureStatus(status).build());

        FeatureStatus reported = registry.sessions().getFirst().features();
        assertThat(reported).isNotNull();
        assertThat(reported.serverFeatures()).isNull();
        assertThat(reported.voice()).isNotNull();
        assertThat(reported.toProto().getServerFeaturesAbsent()).isTrue();
    }

    private List<ProxyServer> proxyServersOf(String instanceId) {
        return registry.sessions().stream()
            .filter(session -> session.instanceId().equals(instanceId))
            .flatMap(session -> session.proxyServers().stream())
            .toList();
    }

    private void accept(RealtimeConnectionState from, NetworkEnvelopeFixtures fixture) {
        assertThat(hub.accept(from, fixture.envelope())).isEqualTo(NetworkHub.Disposition.HANDLED);
    }

    private RealtimeConnectionState core(String instanceId) {
        return core(instanceId, "Proxy");
    }

    private RealtimeConnectionState core(String instanceId, String name) {
        return join(principal(ServerRole.SERVER_ROLE_CORE, MinecraftCredential.instanceKey(), instanceId, name),
            Topic.TOPIC_NETWORK_MEMBER_ACTIONS, Topic.TOPIC_NETWORK_REPLAY_CAPTURE, Topic.TOPIC_NETWORK_ROSTER);
    }

    private RealtimeConnectionState member(String keyId, String name) {
        return member(MinecraftCredential.serverKey(ServerKeyScope.BEHIND_PROXY, keyId, name), name + "-instance", name);
    }

    private RealtimeConnectionState member(MinecraftCredential credential, String instanceId, String name) {
        return join(principal(ServerRole.SERVER_ROLE_MEMBER, credential, instanceId, name),
            Topic.TOPIC_NETWORK_MODERATION, Topic.TOPIC_NETWORK_REPLAY_CAPTURE);
    }

    private RealtimeConnectionState join(RealtimePrincipal principal, Topic... topics) {
        RealtimeConnectionState state = admitted(principal);
        greet(state, principal, topics);
        return state;
    }

    private RealtimeConnectionState admitted(RealtimePrincipal principal) {
        RealtimeConnectionState state = unauthenticated();
        assertThat(hub.admit(socket(), state, principal)).isEqualTo(NetworkHub.Admission.ADMITTED);
        return state;
    }

    private void greet(RealtimeConnectionState state, RealtimePrincipal principal, Topic... topics) {
        state.authenticate(principal);
        for (Topic topic : topics) {
            state.subscribe(topic);
        }
        hub.welcome(state);
    }

    private RealtimeConnectionState unauthenticated() {
        return new RealtimeConnectionState(new RealtimeOutbox(100, 1 << 20), clock);
    }

    private static RealtimePrincipal principal(ServerRole role, MinecraftCredential credential, String instanceId, String name) {
        return RealtimePrincipal.minecraft(TestServers.server("Server", "owner@example.com"), instanceId, credential, role, name,
            "3.0.0");
    }

    private static WebSocketSession socket() {
        WebSocketSession socket = mock(WebSocketSession.class);
        when(socket.isOpen()).thenReturn(true);
        return socket;
    }

    private List<PayloadCase> sentTo(RealtimeConnectionState to) {
        return outbound.to(to.getConnectionId()).stream().map(RealtimeEnvelope::getPayloadCase).toList();
    }

    private RealtimeEnvelope only(RealtimeConnectionState to, PayloadCase payload) {
        List<RealtimeEnvelope> matching = outbound.to(to.getConnectionId()).stream()
            .filter(envelope -> envelope.getPayloadCase() == payload)
            .toList();
        assertThat(matching).hasSize(1);
        return matching.get(0);
    }

    private static ServerKey key(boolean allowProxyCommands) {
        return new ServerKey("lobby-key", "lobby", ServerKeyScope.BEHIND_PROXY, allowProxyCommands, "l".repeat(64), "abcdefgh",
            null, Instant.EPOCH, null);
    }

    private static MemberActionRequest action(MemberActionKind kind, String requestId) {
        return MemberActionRequest.newBuilder().setRequestId(requestId).setKind(kind).setActorUuid(STAFF).build();
    }

    private static RealtimeEnvelope envelope(MemberActionRequest request) {
        return RealtimeEnvelope.newBuilder().setMemberAction(request).build();
    }

    private static RealtimeEnvelope proxyCommand(String requestId) {
        return RealtimeEnvelope.newBuilder().setMemberAction(MemberActionRequest.newBuilder().setRequestId(requestId)
            .setKind(MemberActionKind.MEMBER_ACTION_KIND_PROXY_COMMAND).setCommandLine("stafflist")).build();
    }

    private static RealtimeEnvelope moderation(String epoch, long revision) {
        return RealtimeEnvelope.newBuilder().setModerationState(ModerationStateEvent.newBuilder()
            .setEpoch(epoch).setRevision(revision)
            .addFrozen(FrozenPlayer.newBuilder().setMinecraftUuid(TARGET).setStaffUuid(STAFF).setFrozenAt(1))).build();
    }

    private static RealtimeEnvelope capture(String requestId, String server) {
        return replayRequest(requestId, server, ReplayRequestAction.REPLAY_REQUEST_ACTION_CAPTURE);
    }

    private static RealtimeEnvelope replayStatus(String requestId, String server) {
        return replayRequest(requestId, server, ReplayRequestAction.REPLAY_REQUEST_ACTION_RECORDING_STATUS);
    }

    private static RealtimeEnvelope replayRequest(String requestId, String server, ReplayRequestAction action) {
        return RealtimeEnvelope.newBuilder().setReplayCaptureRequest(ReplayCaptureRequest.newBuilder().setRequestId(requestId)
            .setTargetUuid(TARGET).setTargetName("Steve").setExpectedServer(server)
            .setAction(action)).build();
    }

    private static RealtimeEnvelope statWipes(int count) {
        StatWipePushEvent.Builder push = StatWipePushEvent.newBuilder();
        for (int index = 0; index < count; index++) {
            push.addStatWipes(SyncPendingStatWipe.newBuilder().setMinecraftUuid(TARGET).setUsername("Steve")
                .setPunishmentId("p" + index));
        }
        return RealtimeEnvelope.newBuilder().setStatWipePush(push).build();
    }

    private void announceTarget() {
        hub.onPluginTargetChanged();
    }

    private NetworkHub hubOver(NetworkSessionRegistry sessions) {
        return hubOver(sessions, new CaptureRequests(clock), FeatureSettingsEvent::getDefaultInstance);
    }

    private NetworkHub hubOver(NetworkSessionRegistry sessions, CaptureRequests captureRequests, FeatureSettingsSource featureSettings) {
        hostedPlayers = new HostedPlayerIndex();
        NetworkVoiceRoster voiceRoster = new NetworkVoiceRoster(sessions, outbound, clock);
        watchLists = new NetworkWatchLists(sessions, outbound, voiceRoster, hostedPlayers);
        return new NetworkHub(sessions, outbound, new ModerationStateCache(clock), hostedPlayers, captureRequests,
            statWipeDeliveries, serverKeys, featureSettings, voiceRoster, watchLists, pluginTargets, clock);
    }

    private static final class ClosingOnLookup extends NetworkSessionRegistry {
        private Optional<Runnable> onNextLookup = Optional.empty();

        void closeOnNextLookup(Runnable close) {
            onNextLookup = Optional.of(close);
        }

        @Override
        Optional<NetworkSession> get(String connectionId) {
            Optional<NetworkSession> found = super.get(connectionId);
            Optional<Runnable> pending = onNextLookup;
            onNextLookup = Optional.empty();
            pending.ifPresent(Runnable::run);
            return found;
        }
    }

    private static FeatureSettingsEvent replaySettingsAt(long version) {
        return FeatureSettingsEvent.newBuilder().setVersion(version).setReplays(ReplaySettings.newBuilder().setEnabled(true)).build();
    }

    @Test
    void aVoiceChangeKeepsTheReplaySettingsTheServersAlreadyHave() {
        hub.onFeatureSettingsChanged(new FeatureSettingsChanged(replaySettingsAt(3)));
        RealtimeConnectionState core = join(principal(ServerRole.SERVER_ROLE_CORE, MinecraftCredential.instanceKey(), "paper", "Paper"),
            Topic.TOPIC_MINECRAFT_FEATURE_SETTINGS);
        outbound.sent.clear();

        hub.onFeatureSettingsChanged(new FeatureSettingsChanged(FeatureSettingsEvent.newBuilder()
            .setVoice(VoiceSettings.newBuilder().setVersion(2).setProcessingActive(true)).build()));

        FeatureSettingsEvent sent = only(core, PayloadCase.FEATURE_SETTINGS).getFeatureSettings();
        assertThat(sent.getVersion()).isEqualTo(3);
        assertThat(sent.getReplays().getEnabled()).isTrue();
        assertThat(sent.getVoice().getProcessingActive()).isTrue();
    }

    @Test
    void aReplayChangeBeforeAnySettingsWereSentStillCarriesTheVoiceSection() {
        FeatureSettingsEvent composed = FeatureSettingsEvent.newBuilder()
            .setVoice(VoiceSettings.newBuilder().setVersion(6).setProcessingActive(true)).build();
        AtomicBoolean readable = new AtomicBoolean();
        hub = hubOver(registry, new CaptureRequests(clock), () -> {
            if (!readable.get()) {
                throw new IllegalStateException("settings unavailable");
            }
            return composed;
        });
        RealtimeConnectionState core = join(principal(ServerRole.SERVER_ROLE_CORE, MinecraftCredential.instanceKey(), "paper", "Paper"),
            Topic.TOPIC_MINECRAFT_FEATURE_SETTINGS);
        readable.set(true);

        hub.onFeatureSettingsChanged(new FeatureSettingsChanged(replaySettingsAt(2)));

        FeatureSettingsEvent sent = only(core, PayloadCase.FEATURE_SETTINGS).getFeatureSettings();
        assertThat(sent.getReplays().getEnabled()).isTrue();
        assertThat(sent.getVoice().getVersion()).isEqualTo(6);
    }

    @Test
    void aMemberHearsOnlyTheVoiceMutesOfThePlayersPlacedOnIt() {
        RealtimeConnectionState core = voiceCore("proxy-instance");
        RealtimeConnectionState lobby = voiceMember("lobby-key", "lobby");
        RealtimeConnectionState survival = voiceMember("survival-key", "survival");
        outbound.sent.clear();

        hub.accept(core, placements(placement(STAFF, "Lobby"), placement(TARGET, "survival")));
        assertThat(hub.accept(core, voiceRoster("e1", 1, 0, 1, mute(STAFF, 5_000_000_000_000L), permanentMute(TARGET))))
            .isEqualTo(NetworkHub.Disposition.HANDLED);
        hub.publishVoiceRosters();

        VoiceMuteRosterEvent toLobby = only(lobby, PayloadCase.VOICE_MUTE_ROSTER).getVoiceMuteRoster();
        assertThat(toLobby.getEntriesList()).extracting(VoiceMuteEntry::getMinecraftUuid).containsExactly(STAFF);
        assertThat(toLobby.getEntries(0).getUntilMs()).isEqualTo(5_000_000_000_000L);
        assertThat(toLobby.getSourceInstanceId()).isEqualTo(NetworkVoiceRoster.SOURCE);
        VoiceMuteRosterEvent toSurvival = only(survival, PayloadCase.VOICE_MUTE_ROSTER).getVoiceMuteRoster();
        assertThat(toSurvival.getEntriesList()).extracting(VoiceMuteEntry::getMinecraftUuid).containsExactly(TARGET);
        assertThat(toSurvival.getEntries(0).hasUntilMs()).isFalse();
        assertThat(toSurvival.getEpoch()).isEqualTo(toLobby.getEpoch()).isNotEqualTo("e1");
    }

    @Test
    void everyMemberHearsEveryChatMuteAndMutedCommandAtOnce() {
        RealtimeConnectionState core = voiceCore("proxy-instance");
        RealtimeConnectionState lobby = voiceMember("lobby-key", "lobby");
        RealtimeConnectionState survival = voiceMember("survival-key", "survival");
        hub.accept(core, placements(placement(STAFF, "lobby"), placement(TARGET, "lobby")));
        outbound.sent.clear();

        hub.accept(core, chatMutes(1, List.of("me", "tell"), TARGET));

        for (RealtimeConnectionState member : List.of(lobby, survival)) {
            VoiceMuteRosterEvent roster = only(member, PayloadCase.VOICE_MUTE_ROSTER).getVoiceMuteRoster();
            assertThat(roster.getChatEntriesList()).extracting(ChatMuteEntry::getMinecraftUuid).containsExactly(TARGET);
            assertThat(roster.getMutedCommandsList()).containsExactlyInAnyOrder("me", "tell");
            assertThat(roster.getEntriesList()).isEmpty();
        }
        outbound.sent.clear();

        hub.accept(core, chatMutes(2, List.of("me", "tell")));
        assertThat(only(survival, PayloadCase.VOICE_MUTE_ROSTER).getVoiceMuteRoster().getChatEntriesList()).isEmpty();
    }

    @Test
    void anExpiredChatMuteIsDroppedFromTheNextRoster() {
        RealtimeConnectionState core = voiceCore("proxy-instance");
        RealtimeConnectionState lobby = voiceMember("lobby-key", "lobby");
        hub.accept(core, placements(placement(TARGET, "lobby")));
        hub.accept(core, RealtimeEnvelope.newBuilder().setVoiceMuteRoster(VoiceMuteRosterEvent.newBuilder()
            .setEpoch("e1").setRevision(1).setPageCount(1).addChatEntries(ChatMuteEntry.newBuilder()
                .setMinecraftUuid(TARGET).setUntilMs(clock.millis() + 1_000))).build());
        assertThat(only(lobby, PayloadCase.VOICE_MUTE_ROSTER).getVoiceMuteRoster().getChatEntriesList()).hasSize(1);

        clock.advance(Duration.ofSeconds(2));
        RealtimeConnectionState survival = voiceMember("survival-key", "survival");
        hub.publishVoiceRosters();

        assertThat(only(survival, PayloadCase.VOICE_MUTE_ROSTER).getVoiceMuteRoster().getChatEntriesList()).isEmpty();
    }

    @Test
    void aVoiceCaptureGoesOnlyToTheNamedVoiceMemberAndItsResultReturnsToTheCore() {
        RealtimeConnectionState core = voiceCore("proxy-instance");
        RealtimeConnectionState lobby = voiceMember("lobby-key", "lobby");
        outbound.sent.clear();

        hub.accept(core, voiceCapture("v1", "survival"));
        assertThat(only(core, PayloadCase.VOICE_CAPTURE_RESULT).getVoiceCaptureResult().getOutcome())
            .isEqualTo(VoiceCaptureOutcome.VOICE_CAPTURE_OUTCOME_NO_SERVER_CONNECTED);

        outbound.sent.clear();
        hub.accept(core, voiceCapture("v2", "LOBBY"));
        VoiceCaptureRequest routed = only(lobby, PayloadCase.VOICE_CAPTURE_REQUEST).getVoiceCaptureRequest();
        assertThat(routed.getRequesterKind()).isEqualTo(VoiceCaptureRequesterKind.VOICE_CAPTURE_REQUESTER_KIND_CORE);
        assertThat(routed.getRequesterInstanceId()).isEqualTo("proxy-instance");
        assertThat(routed.hasTicketId()).isFalse();
        captures.claim(MediaKind.VOICE, "v2", "lobby", routed.getTargetUuid())
            .ifPresent(grant -> captures.recordMedia(grant, "clip-1"));
        hub.accept(lobby, RealtimeEnvelope.newBuilder().setVoiceCaptureResult(VoiceCaptureResult.newBuilder()
            .setRequestId("v2").setOutcome(VoiceCaptureOutcome.VOICE_CAPTURE_OUTCOME_CAPTURED).setClipId("clip-1")).build());
        assertThat(only(core, PayloadCase.VOICE_CAPTURE_RESULT).getVoiceCaptureResult().getClipId()).isEqualTo("clip-1");
    }

    @Test
    void aVoiceOfferQueryIsAnsweredOnlyByTheMemberItWentTo() {
        RealtimeConnectionState core = voiceCore("proxy-instance");
        RealtimeConnectionState lobby = voiceMember("lobby-key", "lobby");
        RealtimeConnectionState survival = voiceMember("survival-key", "survival");
        outbound.sent.clear();

        hub.accept(core, voiceOffer("o1", "nowhere"));
        assertThat(only(core, PayloadCase.VOICE_OFFER_ANSWER).getVoiceOfferAnswer().getHeard()).isFalse();

        outbound.sent.clear();
        hub.accept(core, voiceOffer("o2", "lobby"));
        assertThat(only(lobby, PayloadCase.VOICE_OFFER_QUERY).getVoiceOfferQuery().getReporterUuid()).isEqualTo(STAFF);
        hub.accept(survival, voiceOfferAnswer("o2", true));
        assertThat(sentTo(core)).doesNotContain(PayloadCase.VOICE_OFFER_ANSWER);
        hub.accept(lobby, voiceOfferAnswer("o2", true));
        assertThat(only(core, PayloadCase.VOICE_OFFER_ANSWER).getVoiceOfferAnswer().getHeard()).isTrue();
    }

    @Test
    void aVoiceOfferThatGoesUnansweredIsAnsweredNotHeard() {
        RealtimeConnectionState core = voiceCore("proxy-instance");
        voiceMember("lobby-key", "lobby");
        hub.accept(core, voiceOffer("o1", "lobby"));
        outbound.sent.clear();

        clock.advance(NetworkLimits.VOICE_OFFER_DEADLINE);
        hub.sweep();

        VoiceOfferAnswer answer = only(core, PayloadCase.VOICE_OFFER_ANSWER).getVoiceOfferAnswer();
        assertThat(answer.getRequestId()).isEqualTo("o1");
        assertThat(answer.getHeard()).isFalse();
    }

    @Test
    void aBufferRankRequestGoesOnlyToTheNamedVoiceMember() {
        RealtimeConnectionState core = voiceCore("proxy-instance");
        RealtimeConnectionState lobby = voiceMember("lobby-key", "lobby");
        RealtimeConnectionState survival = voiceMember("survival-key", "survival");
        outbound.sent.clear();

        hub.accept(core, RealtimeEnvelope.newBuilder().setVoiceBufferRank(VoiceBufferRankRequest.newBuilder()
            .setTargetUuid(TARGET).setExpectedServer("LOBBY").setRank(VoiceBufferRank.VOICE_BUFFER_RANK_REPORTED)).build());

        assertThat(only(lobby, PayloadCase.VOICE_BUFFER_RANK).getVoiceBufferRank().getTargetUuid()).isEqualTo(TARGET);
        assertThat(sentTo(survival)).doesNotContain(PayloadCase.VOICE_BUFFER_RANK);
    }

    @Test
    void aMemberCannotSendVoiceQueriesOrRanks() {
        RealtimeConnectionState lobby = voiceMember("lobby-key", "lobby");

        assertThat(hub.accept(lobby, voiceOffer("o1", "lobby"))).isEqualTo(NetworkHub.Disposition.FORBIDDEN);
        assertThat(hub.accept(lobby, RealtimeEnvelope.newBuilder().setVoiceBufferRank(VoiceBufferRankRequest.newBuilder()
            .setTargetUuid(TARGET).setExpectedServer("lobby").setRank(VoiceBufferRank.VOICE_BUFFER_RANK_REPORTED)).build()))
            .isEqualTo(NetworkHub.Disposition.FORBIDDEN);
    }

    @Test
    void aBackendVoiceCaptureGoesToTheServerThePlayerIsOnWithItsTicket() {
        RealtimeConnectionState core = voiceCore("proxy-instance");
        RealtimeConnectionState lobby = voiceMember("lobby-key", "lobby");
        hub.accept(core, placements(placement(TARGET, "lobby")));
        outbound.sent.clear();

        Optional<String> requestId = hub.requestBackendVoiceCapture(
            new BackendVoiceCapture(TARGET, "ticket-9", clock.instant(), false));

        VoiceCaptureRequest routed = only(lobby, PayloadCase.VOICE_CAPTURE_REQUEST).getVoiceCaptureRequest();
        assertThat(requestId).contains(routed.getRequestId());
        assertThat(routed.getRequesterKind()).isEqualTo(VoiceCaptureRequesterKind.VOICE_CAPTURE_REQUESTER_KIND_BACKEND);
        assertThat(routed.getView()).isEqualTo(VoiceCaptureView.VOICE_CAPTURE_VIEW_TARGET_ONLY);
        assertThat(routed.getTicketId()).isEqualTo("ticket-9");
        assertThat(hub.requestBackendVoiceCapture(new BackendVoiceCapture(STAFF, "ticket-9", clock.instant(), false))).isEmpty();
    }

    @Test
    void aBackendVoiceCaptureAsksForTheConversationWhenContextSpeakersAreOn() {
        RealtimeConnectionState core = voiceCore("proxy-instance");
        RealtimeConnectionState lobby = voiceMember("lobby-key", "lobby");
        hub.accept(core, placements(placement(TARGET, "lobby")));
        outbound.sent.clear();

        hub.requestBackendVoiceCapture(BackendVoiceCapture.liveFlag(TARGET, "ticket-9", clock.instant(), VoiceChatSettings.DEFAULTS));

        assertThat(only(lobby, PayloadCase.VOICE_CAPTURE_REQUEST).getVoiceCaptureRequest().getView())
            .isEqualTo(VoiceCaptureView.VOICE_CAPTURE_VIEW_CONVERSATION);
    }

    @Test
    void aBackendVoiceCaptureOfAPlayerOnAStandaloneServerGoesToItsCoreWhichAloneMayAnswerIt() {
        RealtimeConnectionState paper = standaloneCore("paper-instance");
        RealtimeConnectionState other = standaloneCore("other-instance");
        hub.accept(paper, hosted(TARGET));
        outbound.sent.clear();

        String requestId = hub.requestBackendVoiceCapture(new BackendVoiceCapture(TARGET, "ticket-9", clock.instant(), true)).orElseThrow();

        VoiceCaptureRequest routed = only(paper, PayloadCase.VOICE_CAPTURE_REQUEST).getVoiceCaptureRequest();
        assertThat(routed.getTicketId()).isEqualTo("ticket-9");
        assertThat(sentTo(other)).doesNotContain(PayloadCase.VOICE_CAPTURE_REQUEST);
        RealtimeEnvelope answer = RealtimeEnvelope.newBuilder().setVoiceCaptureResult(VoiceCaptureResult.newBuilder()
            .setRequestId(requestId).setOutcome(VoiceCaptureOutcome.VOICE_CAPTURE_OUTCOME_NOT_BUFFERED)).build();
        hub.accept(other, answer);
        assertThat(captures.claim(MediaKind.VOICE, requestId, "Paper", TARGET)).isPresent();
        assertThat(hub.accept(paper, answer)).isEqualTo(NetworkHub.Disposition.HANDLED);
        assertThat(captures.claim(MediaKind.VOICE, requestId, "Paper", TARGET)).isEmpty();
    }

    @Test
    void aBackendVoiceCaptureEndsWhenTheCoreHostingThePlayerLeaves() {
        RealtimeConnectionState paper = standaloneCore("paper-instance");
        hub.accept(paper, hosted(TARGET));
        String requestId = hub.requestBackendVoiceCapture(new BackendVoiceCapture(TARGET, "ticket-9", clock.instant(), true)).orElseThrow();

        hub.onClosed(new RealtimeConnectionClosedEvent(paper));

        assertThat(captures.claim(MediaKind.VOICE, requestId, "Paper", TARGET)).isEmpty();
    }

    @Test
    void aPlayerWhoseServerIsUnknownIsNotHeardThroughTheirProxy() {
        RealtimeConnectionState proxy = voiceCore("proxy-instance");
        hub.accept(proxy, hosted(TARGET));
        outbound.sent.clear();

        assertThat(watchLists.hosts(TARGET)).isFalse();
        assertThat(hub.requestBackendVoiceCapture(new BackendVoiceCapture(TARGET, "ticket-9", clock.instant(), true))).isEmpty();
        assertThat(sentTo(proxy)).doesNotContain(PayloadCase.VOICE_CAPTURE_REQUEST);
    }

    @Test
    void aWatchedPlayerIsNamedOnlyToTheServerTheyArePlacedOn() {
        RealtimeConnectionState core = settingsServer(ServerRole.SERVER_ROLE_CORE, MinecraftCredential.instanceKey(), "proxy");
        RealtimeConnectionState lobby = settingsMember("lobby");
        RealtimeConnectionState survival = settingsMember("survival");
        hub.accept(core, placements(placement(TARGET, "lobby")));
        outbound.sent.clear();

        watchLists.publish(List.of(TARGET, STAFF), false);

        assertThat(watchLists.hosts(TARGET)).isTrue();
        assertThat(watchLists.hosts(STAFF)).isFalse();
        LiveWatchListEvent sent = only(lobby, PayloadCase.LIVE_WATCH_LIST).getLiveWatchList();
        assertThat(sent.getWatchedUuidsList()).containsExactly(TARGET);
        assertThat(sent.getEveryone()).isFalse();
        assertThat(sentTo(survival)).doesNotContain(PayloadCase.LIVE_WATCH_LIST);
        assertThat(sentTo(core)).doesNotContain(PayloadCase.LIVE_WATCH_LIST);
    }

    @Test
    void aWatchListIsSentAgainOnlyWhenItChangesAndFollowsThePlayer() {
        RealtimeConnectionState core = settingsServer(ServerRole.SERVER_ROLE_CORE, MinecraftCredential.instanceKey(), "proxy");
        RealtimeConnectionState lobby = settingsMember("lobby");
        RealtimeConnectionState survival = settingsMember("survival");
        hub.accept(core, placements(placement(TARGET, "lobby")));
        watchLists.publish(List.of(TARGET), false);
        long first = only(lobby, PayloadCase.LIVE_WATCH_LIST).getLiveWatchList().getRevision();
        outbound.sent.clear();

        watchLists.publish(List.of(TARGET), false);
        assertThat(sentTo(lobby)).doesNotContain(PayloadCase.LIVE_WATCH_LIST);

        hub.accept(core, placements(placement(TARGET, "survival")));
        watchLists.publish(List.of(TARGET), false);

        LiveWatchListEvent emptied = only(lobby, PayloadCase.LIVE_WATCH_LIST).getLiveWatchList();
        assertThat(emptied.getWatchedUuidsList()).isEmpty();
        assertThat(emptied.getRevision()).isGreaterThan(first);
        assertThat(only(survival, PayloadCase.LIVE_WATCH_LIST).getLiveWatchList().getWatchedUuidsList()).containsExactly(TARGET);
    }

    @Test
    void aServerThatConnectsWhileEveryoneIsHeardIsToldAtItsWelcome() {
        watchLists.publish(List.of(TARGET), true);

        RealtimeConnectionState lobby = settingsMember("lobby");

        LiveWatchListEvent sent = only(lobby, PayloadCase.LIVE_WATCH_LIST).getLiveWatchList();
        assertThat(sent.getEveryone()).isTrue();
        assertThat(sent.getWatchedUuidsList()).isEmpty();
    }

    @Test
    void aPlayerMovingToAnotherServerMovesTheirVoiceMuteWithThem() {
        RealtimeConnectionState core = voiceCore("proxy-instance");
        RealtimeConnectionState lobby = voiceMember("lobby-key", "lobby");
        RealtimeConnectionState survival = voiceMember("survival-key", "survival");
        hub.accept(core, placements(placement(TARGET, "lobby")));
        hub.accept(core, voiceRoster("e1", 1, 0, 1, permanentMute(TARGET)));
        hub.publishVoiceRosters();
        long before = only(lobby, PayloadCase.VOICE_MUTE_ROSTER).getVoiceMuteRoster().getRevision();
        outbound.sent.clear();

        hub.accept(core, placements(placement(TARGET, "survival")));
        hub.publishVoiceRosters();

        VoiceMuteRosterEvent toLobby = only(lobby, PayloadCase.VOICE_MUTE_ROSTER).getVoiceMuteRoster();
        assertThat(toLobby.getEntriesList()).isEmpty();
        assertThat(toLobby.getRevision()).isGreaterThan(before);
        assertThat(only(survival, PayloadCase.VOICE_MUTE_ROSTER).getVoiceMuteRoster().getEntriesList())
            .extracting(VoiceMuteEntry::getMinecraftUuid).containsExactly(TARGET);
    }

    @Test
    void aWelcomedMemberGetsItsRosterAtOnceAndAMemberWithoutTheVoiceTopicGetsNone() {
        RealtimeConnectionState core = voiceCore("proxy-instance");
        hub.accept(core, placements(placement(TARGET, "lobby")));
        hub.accept(core, voiceRoster("e1", 1, 0, 1, permanentMute(TARGET)));
        hub.publishVoiceRosters();

        RealtimeConnectionState lobby = voiceMember("lobby-key", "lobby");
        when(serverKeys.findById("older-key")).thenReturn(Optional.of(new ServerKey("older-key", "older",
            ServerKeyScope.BEHIND_PROXY, false, "o".repeat(64), "ijklmnop", null, Instant.EPOCH, null)));
        hub.accept(core, placements(placement(TARGET, "lobby"), placement(STAFF, "older")));
        RealtimeConnectionState older = member("older-key", "older");
        hub.publishVoiceRosters();

        assertThat(only(lobby, PayloadCase.VOICE_MUTE_ROSTER).getVoiceMuteRoster().getEntriesList())
            .extracting(VoiceMuteEntry::getMinecraftUuid).containsExactly(TARGET);
        assertThat(outbound.to(older.getConnectionId())).extracting(RealtimeEnvelope::getPayloadCase)
            .doesNotContain(PayloadCase.VOICE_MUTE_ROSTER);
    }

    @Test
    void aPagedRosterAppliesOnlyOnceEveryPageArrivedAndAStaleRevisionIsIgnored() {
        RealtimeConnectionState core = voiceCore("proxy-instance");
        RealtimeConnectionState lobby = voiceMember("lobby-key", "lobby");
        hub.accept(core, placements(placement(STAFF, "lobby"), placement(TARGET, "lobby")));
        outbound.sent.clear();

        hub.accept(core, voiceRoster("e1", 2, 0, 2, permanentMute(STAFF)));
        hub.publishVoiceRosters();
        assertThat(outbound.to(lobby.getConnectionId())).extracting(RealtimeEnvelope::getPayloadCase)
            .doesNotContain(PayloadCase.VOICE_MUTE_ROSTER);

        hub.accept(core, voiceRoster("e1", 2, 1, 2, permanentMute(TARGET)));
        hub.publishVoiceRosters();
        assertThat(only(lobby, PayloadCase.VOICE_MUTE_ROSTER).getVoiceMuteRoster().getEntriesList()).hasSize(2);
        outbound.sent.clear();

        hub.accept(core, voiceRoster("e1", 1, 0, 1));
        hub.publishVoiceRosters();
        assertThat(outbound.to(lobby.getConnectionId())).extracting(RealtimeEnvelope::getPayloadCase)
            .doesNotContain(PayloadCase.VOICE_MUTE_ROSTER);
    }

    @Test
    void membersMayNeitherPlacePlayersNorSendAVoiceRoster() {
        voiceCore("proxy-instance");
        RealtimeConnectionState lobby = voiceMember("lobby-key", "lobby");

        assertThat(hub.accept(lobby, placements(placement(TARGET, "lobby")))).isEqualTo(NetworkHub.Disposition.FORBIDDEN);
        assertThat(hub.accept(lobby, voiceRoster("e1", 1, 0, 1, permanentMute(TARGET))))
            .isEqualTo(NetworkHub.Disposition.FORBIDDEN);
    }

    @Test
    void theVoiceMutesOfACoreThatLeftAreLiftedOnceItIsRetired() {
        RealtimeConnectionState core = voiceCore("proxy-instance");
        RealtimeConnectionState lobby = voiceMember("lobby-key", "lobby");
        RealtimeConnectionState other = voiceCore("proxy-b");
        hub.accept(core, placements(placement(TARGET, "lobby")));
        hub.accept(other, placements(placement(STAFF, "lobby")));
        hub.accept(other, voiceRoster("e2", 1, 0, 1));
        hub.accept(core, voiceRoster("e1", 1, 0, 1, permanentMute(TARGET)));
        hub.publishVoiceRosters();
        hub.onClosed(new RealtimeConnectionClosedEvent(core));
        outbound.sent.clear();

        hub.publishVoiceRosters();
        assertThat(outbound.to(lobby.getConnectionId())).extracting(RealtimeEnvelope::getPayloadCase)
            .doesNotContain(PayloadCase.VOICE_MUTE_ROSTER);

        clock.advance(NetworkLimits.RETIRE_AFTER.plusSeconds(1));
        hub.publishVoiceRosters();
        assertThat(only(lobby, PayloadCase.VOICE_MUTE_ROSTER).getVoiceMuteRoster().getEntriesList()).isEmpty();
    }

    @Test
    void aDeadCoreNoLongerMutesAPlayerWhoMovedToALiveOne() {
        RealtimeConnectionState dead = voiceCore("proxy-instance");
        RealtimeConnectionState live = voiceCore("proxy-b");
        RealtimeConnectionState lobby = voiceMember("lobby-key", "lobby");
        hub.accept(dead, placements(placement(TARGET, "lobby"), placement(STAFF, "lobby")));
        hub.accept(live, placements());
        hub.accept(live, voiceRoster("e2", 1, 0, 1));
        hub.accept(dead, chatMutes(1, List.of(), TARGET, STAFF));
        assertThat(chatMutedOn(lobby)).containsExactlyInAnyOrder(TARGET, STAFF);
        hub.onClosed(new RealtimeConnectionClosedEvent(dead));
        outbound.sent.clear();

        hub.accept(live, placements(placement(TARGET, "lobby")));
        hub.publishVoiceRosters();

        assertThat(chatMutedOn(lobby)).containsExactly(STAFF);
    }

    @Test
    void theVoiceMutesOfTheOnlyCoreAreLiftedOnceItIsRetired() {
        RealtimeConnectionState core = voiceCore("proxy-instance");
        RealtimeConnectionState lobby = voiceMember("lobby-key", "lobby");
        hub.accept(core, placements(placement(TARGET, "lobby")));
        hub.accept(core, voiceRoster("e1", 1, 0, 1, permanentMute(TARGET)));
        hub.publishVoiceRosters();
        assertThat(only(lobby, PayloadCase.VOICE_MUTE_ROSTER).getVoiceMuteRoster().getEntriesList()).hasSize(1);
        hub.onClosed(new RealtimeConnectionClosedEvent(core));
        outbound.sent.clear();

        hub.publishVoiceRosters();
        assertThat(outbound.to(lobby.getConnectionId())).extracting(RealtimeEnvelope::getPayloadCase)
            .doesNotContain(PayloadCase.VOICE_MUTE_ROSTER);

        clock.advance(NetworkLimits.RETIRE_AFTER.plusSeconds(1));
        hub.publishVoiceRosters();
        assertThat(only(lobby, PayloadCase.VOICE_MUTE_ROSTER).getVoiceMuteRoster().getEntriesList()).isEmpty();
    }

    @Test
    void anExpiredVoiceMuteIsDroppedFromTheNextRoster() {
        RealtimeConnectionState core = voiceCore("proxy-instance");
        RealtimeConnectionState lobby = voiceMember("lobby-key", "lobby");
        outbound.sent.clear();
        hub.accept(core, placements(placement(TARGET, "lobby")));
        hub.accept(core, voiceRoster("e1", 1, 0, 1, mute(TARGET, clock.millis() + 1_000)));
        hub.publishVoiceRosters();
        assertThat(only(lobby, PayloadCase.VOICE_MUTE_ROSTER).getVoiceMuteRoster().getEntriesList()).hasSize(1);
        outbound.sent.clear();

        clock.advance(Duration.ofSeconds(2));
        hub.accept(core, placements(placement(STAFF, "survival")));
        hub.publishVoiceRosters();

        assertThat(only(lobby, PayloadCase.VOICE_MUTE_ROSTER).getVoiceMuteRoster().getEntriesList()).isEmpty();
    }

    @Test
    void aMemberThatReconnectsKeepsApplyingRosterChanges() {
        RealtimeConnectionState core = voiceCore("proxy-instance");
        RealtimeConnectionState lobby = voiceMember("lobby-key", "lobby");
        hub.accept(core, placements(placement(TARGET, "lobby")));
        for (long round = 1; round <= 5; round++) {
            hub.accept(core, voiceRoster("e1", round, 0, 1, round % 2 == 0 ? new VoiceMuteEntry[0]
                : new VoiceMuteEntry[] {permanentMute(TARGET)}));
            hub.publishVoiceRosters();
        }
        long applied = outbound.to(lobby.getConnectionId()).stream()
            .filter(envelope -> envelope.getPayloadCase() == PayloadCase.VOICE_MUTE_ROSTER)
            .mapToLong(envelope -> envelope.getVoiceMuteRoster().getRevision()).max().orElseThrow();
        hub.onClosed(new RealtimeConnectionClosedEvent(lobby));
        outbound.sent.clear();

        RealtimeConnectionState again = voiceMember("lobby-key", "lobby");
        VoiceMuteRosterEvent welcome = only(again, PayloadCase.VOICE_MUTE_ROSTER).getVoiceMuteRoster();
        assertThat(welcome.getRevision()).isGreaterThan(applied);
        outbound.sent.clear();

        hub.accept(core, voiceRoster("e1", 6, 0, 1));
        hub.publishVoiceRosters();

        VoiceMuteRosterEvent change = only(again, PayloadCase.VOICE_MUTE_ROSTER).getVoiceMuteRoster();
        assertThat(change.getEntriesList()).isEmpty();
        assertThat(change.getEpoch()).isEqualTo(welcome.getEpoch());
        assertThat(change.getRevision()).isGreaterThan(welcome.getRevision());
    }

    @Test
    void aCoreThatDisconnectsKeepsItsPlayersMutedOnTheMembersUntilItIsRetired() {
        RealtimeConnectionState core = voiceCore("proxy-instance");
        RealtimeConnectionState lobby = voiceMember("lobby-key", "lobby");
        hub.accept(core, placements(placement(TARGET, "lobby")));
        hub.accept(core, voiceRoster("e1", 1, 0, 1, permanentMute(TARGET)));
        hub.publishVoiceRosters();
        hub.onClosed(new RealtimeConnectionClosedEvent(core));
        outbound.sent.clear();

        hub.publishVoiceRosters();
        assertThat(outbound.to(lobby.getConnectionId())).extracting(RealtimeEnvelope::getPayloadCase)
            .doesNotContain(PayloadCase.VOICE_MUTE_ROSTER);

        hub.onClosed(new RealtimeConnectionClosedEvent(lobby));
        RealtimeConnectionState again = voiceMember("lobby-key", "lobby");
        assertThat(only(again, PayloadCase.VOICE_MUTE_ROSTER).getVoiceMuteRoster().getEntriesList())
            .extracting(VoiceMuteEntry::getMinecraftUuid).containsExactly(TARGET);
    }

    @Test
    void aReturningCoreChangesNothingOnTheMembersUntilItsSnapshotIsComplete() {
        RealtimeConnectionState core = voiceCore("proxy-instance");
        RealtimeConnectionState lobby = voiceMember("lobby-key", "lobby");
        hub.accept(core, placements(placement(TARGET, "lobby"), placement(STAFF, "lobby")));
        hub.accept(core, voiceRoster("e1", 1, 0, 1, permanentMute(TARGET), permanentMute(STAFF)));
        hub.publishVoiceRosters();
        hub.onClosed(new RealtimeConnectionClosedEvent(core));

        RealtimeConnectionState returned = voiceCore("proxy-instance");
        hub.accept(returned, voiceRoster("e1", 2, 0, 1, permanentMute(TARGET), permanentMute(STAFF)));
        hub.accept(returned, snapshotPart(true, false, placement(TARGET, "lobby")));
        outbound.sent.clear();
        hub.publishVoiceRosters();
        assertThat(outbound.to(lobby.getConnectionId())).extracting(RealtimeEnvelope::getPayloadCase)
            .doesNotContain(PayloadCase.VOICE_MUTE_ROSTER);

        hub.accept(returned, snapshotPart(false, true, placement(STAFF, "survival")));
        hub.publishVoiceRosters();
        assertThat(only(lobby, PayloadCase.VOICE_MUTE_ROSTER).getVoiceMuteRoster().getEntriesList())
            .extracting(VoiceMuteEntry::getMinecraftUuid).containsExactly(TARGET);
    }

    @Test
    void aCoreWhoseSnapshotNeverCompletesIsRoutedFromWhatItPlacedOnceTheWaitIsOver() {
        RealtimeConnectionState core = voiceCore("proxy-instance");
        RealtimeConnectionState lobby = voiceMember("lobby-key", "lobby");
        hub.accept(core, voiceRoster("e1", 1, 0, 1, permanentMute(TARGET)));
        hub.accept(core, snapshotPart(true, false, placement(TARGET, "lobby")));
        hub.publishVoiceRosters();
        assertThat(outbound.to(lobby.getConnectionId())).extracting(RealtimeEnvelope::getPayloadCase)
            .doesNotContain(PayloadCase.VOICE_MUTE_ROSTER);

        clock.advance(NetworkLimits.FIRST_PLACEMENT_SNAPSHOT_WAIT);
        hub.publishVoiceRosters();

        assertThat(only(lobby, PayloadCase.VOICE_MUTE_ROSTER).getVoiceMuteRoster().getEntriesList())
            .extracting(VoiceMuteEntry::getMinecraftUuid).containsExactly(TARGET);
    }

    @Test
    void aLaterCompleteSnapshotKeepsMuteChangesFlowingWhileItStreams() {
        RealtimeConnectionState core = voiceCore("proxy-instance");
        RealtimeConnectionState lobby = voiceMember("lobby-key", "lobby");
        hub.accept(core, placements(placement(TARGET, "lobby"), placement(STAFF, "lobby")));
        hub.accept(core, voiceRoster("e1", 1, 0, 1, permanentMute(TARGET)));
        hub.publishVoiceRosters();

        hub.accept(core, snapshotPart(true, false, placement(TARGET, "lobby")));
        outbound.sent.clear();
        hub.accept(core, voiceRoster("e1", 2, 0, 1, permanentMute(TARGET), permanentMute(STAFF)));
        hub.publishVoiceRosters();

        assertThat(only(lobby, PayloadCase.VOICE_MUTE_ROSTER).getVoiceMuteRoster().getEntriesList())
            .extracting(VoiceMuteEntry::getMinecraftUuid).containsExactlyInAnyOrder(TARGET, STAFF);
    }

    @Test
    void aFullSnapshotSentAllAtOnceIsNotDroppedByTheRateLimit() {
        RealtimeConnectionState core = voiceCore("proxy-instance");
        RealtimeConnectionState lobby = voiceMember("lobby-key", "lobby");
        hub.accept(core, voiceRoster("e1", 1, 0, 1, permanentMute(TARGET)));
        for (int part = 0; part < NetworkLimits.HOSTED_PLAYER_EVENT_BURST - 1; part++) {
            hub.accept(core, snapshotPart(part == 0, false));
        }
        hub.accept(core, snapshotPart(false, true, placement(TARGET, "lobby")));
        hub.publishVoiceRosters();

        assertThat(only(lobby, PayloadCase.VOICE_MUTE_ROSTER).getVoiceMuteRoster().getEntriesList())
            .extracting(VoiceMuteEntry::getMinecraftUuid).containsExactly(TARGET);
    }

    @Test
    void aMemberWelcomedBeforeAnyCoreReportedGetsNoRosterUntilOneHas() {
        RealtimeConnectionState lobby = voiceMember("lobby-key", "lobby");
        hub.publishVoiceRosters();
        assertThat(outbound.to(lobby.getConnectionId())).extracting(RealtimeEnvelope::getPayloadCase)
            .doesNotContain(PayloadCase.VOICE_MUTE_ROSTER);

        RealtimeConnectionState core = voiceCore("proxy-instance");
        hub.accept(core, voiceRoster("e1", 1, 0, 1, permanentMute(TARGET)));
        hub.publishVoiceRosters();
        assertThat(outbound.to(lobby.getConnectionId())).extracting(RealtimeEnvelope::getPayloadCase)
            .doesNotContain(PayloadCase.VOICE_MUTE_ROSTER);

        hub.accept(core, placements(placement(TARGET, "lobby")));
        hub.publishVoiceRosters();
        assertThat(only(lobby, PayloadCase.VOICE_MUTE_ROSTER).getVoiceMuteRoster().getEntriesList())
            .extracting(VoiceMuteEntry::getMinecraftUuid).containsExactly(TARGET);
    }

    @Test
    void aFrozenPlayerBeyondTheFirstPageReachesAMemberThatReadsPages() {
        RealtimeConnectionState core = core("proxy-instance");
        RealtimeConnectionState member = pagingMember("lobby");

        hub.accept(core, moderationPage(1, 0, 2, NetworkLimits.MODERATION_PAGE_ENTRIES));
        assertThat(outbound.to(member.getConnectionId())).isEmpty();
        hub.accept(core, moderationPage(1, 1, 2, 44));

        assertThat(outbound.sent).filteredOn(sent -> sent.connectionId().equals(member.getConnectionId()))
            .extracting(RecordingOutbound.Sent::slot)
            .containsExactly("moderation:proxy-instance", "moderation:proxy-instance:1");
        assertThat(moderationTo(member)).extracting(ModerationStateEvent::getPage).containsExactly(0, 1);
        assertThat(moderationTo(member)).allSatisfy(page -> {
            assertThat(page.getSourceInstanceId()).isEqualTo("proxy-instance");
            assertThat(page.getPageCount()).isEqualTo(2);
        });
        assertThat(frozenIn(moderationTo(member))).hasSize(NetworkLimits.MODERATION_PAGE_ENTRIES + 44).doesNotHaveDuplicates();

        RealtimeConnectionState late = pagingMember("survival");
        assertThat(moderationTo(late)).isEqualTo(moderationTo(member));
    }

    @Test
    void aMemberThatReadsNoPagesGetsEveryPageAsASourceOfItsOwnUntilThePageIsGone() {
        RealtimeConnectionState core = core("proxy-instance");
        RealtimeConnectionState older = member("lobby-key", "lobby");

        hub.accept(core, moderationPage(1, 0, 2, NetworkLimits.MODERATION_PAGE_ENTRIES));
        hub.accept(core, moderationPage(1, 1, 2, 44));

        assertThat(moderationTo(older)).extracting(ModerationStateEvent::getSourceInstanceId)
            .containsExactly("proxy-instance", "proxy-instance#1");
        assertThat(moderationTo(older)).allSatisfy(source -> {
            assertThat(source.getPage()).isZero();
            assertThat(source.getPageCount()).isZero();
            assertThat(source.getRetired()).isFalse();
        });
        assertThat(frozenIn(moderationTo(older))).hasSize(NetworkLimits.MODERATION_PAGE_ENTRIES + 44).doesNotHaveDuplicates();
        outbound.sent.clear();

        hub.accept(core, moderation("e1", 2));
        assertThat(moderationTo(older)).extracting(ModerationStateEvent::getSourceInstanceId)
            .containsExactly("proxy-instance", "proxy-instance#1");
        assertThat(moderationTo(older)).extracting(ModerationStateEvent::getRetired).containsExactly(false, true);
        outbound.sent.clear();

        hub.onClosed(new RealtimeConnectionClosedEvent(core));
        clock.advance(NetworkLimits.RETIRE_AFTER.plusSeconds(1));
        hub.sweep();
        assertThat(moderationTo(older)).hasSize(2).allMatch(ModerationStateEvent::getRetired);
    }

    @Test
    void anIncompleteModerationRoundNeverReplacesTheLastCompleteOne() {
        RealtimeConnectionState core = core("proxy-instance");
        RealtimeConnectionState member = pagingMember("lobby");
        hub.accept(core, moderation("e1", 1));
        outbound.sent.clear();

        hub.accept(core, moderationPage(2, 0, 2, 1));
        hub.accept(core, moderationPage(3, 1, 2, 1));
        hub.accept(core, moderationPage(2, 1, 2, 1));

        assertThat(outbound.to(member.getConnectionId())).isEmpty();
        assertThat(moderationTo(pagingMember("survival"))).extracting(ModerationStateEvent::getRevision).containsExactly(1L);

        hub.accept(core, moderationPage(3, 0, 2, 1));
        assertThat(moderationTo(member)).extracting(ModerationStateEvent::getRevision).containsExactly(3L, 3L);
        assertThat(moderationTo(member)).extracting(ModerationStateEvent::getPage).containsExactly(0, 1);
        outbound.sent.clear();

        hub.accept(core, moderationPage(3, 0, 2, 1));
        hub.accept(core, moderationPage(3, 1, 2, 1));
        assertThat(moderationTo(member)).hasSize(2);
    }

    @Test
    void aModerationPageOutsideItsRoundIsRefused() {
        RealtimeConnectionState core = core("proxy-instance");
        RealtimeConnectionState member = pagingMember("lobby");

        hub.accept(core, moderationPage(1, 2, 2, 1));
        hub.accept(core, moderationPage(1, 0, NetworkLimits.MODERATION_MAX_PAGES + 1, 1));

        assertThat(outbound.to(member.getConnectionId())).isEmpty();
    }

    @Test
    void aReportOverItsRateIsAskedForAgain() {
        RealtimeConnectionState core = voiceCore("proxy-instance");
        for (int event = 0; event < NetworkLimits.HOSTED_PLAYER_EVENT_BURST; event++) {
            hub.accept(core, snapshotPart(false, false));
        }
        hub.requestLostReports();
        assertThat(sentTo(core)).doesNotContain(PayloadCase.NETWORK_RESEND);

        hub.accept(core, snapshotPart(false, false, placement(TARGET, "lobby")));
        hub.requestLostReports();
        hub.requestLostReports();
        assertThat(only(core, PayloadCase.NETWORK_RESEND).getNetworkResend())
            .isEqualTo(NetworkResendRequest.newBuilder().setHostedPlayers(true).build());
        outbound.sent.clear();

        for (int page = 0; page <= NetworkLimits.VOICE_ROSTER_PAGES_PER_SECOND; page++) {
            hub.accept(core, voiceRoster("e1", page + 1, 0, 1));
        }
        for (int page = 0; page <= NetworkLimits.MODERATION_PAGE_BURST; page++) {
            hub.accept(core, moderation("e1", page + 1));
        }
        hub.requestLostReports();
        assertThat(sentTo(core)).doesNotContain(PayloadCase.NETWORK_RESEND);

        clock.advance(NetworkLimits.RESEND_REQUEST_INTERVAL);
        hub.requestLostReports();
        assertThat(only(core, PayloadCase.NETWORK_RESEND).getNetworkResend())
            .isEqualTo(NetworkResendRequest.newBuilder().setModerationState(true).setVoiceMuteRoster(true).build());
    }

    @Test
    void aMessageDroppedBeforeItWasReadIsAskedForAgain() {
        RealtimeConnectionState core = core("proxy-instance");
        RealtimeConnectionState member = member("lobby-key", "lobby");

        hub.messageDropped(core);
        hub.messageDropped(member);
        hub.requestLostReports();

        assertThat(only(core, PayloadCase.NETWORK_RESEND).getNetworkResend()).isEqualTo(NetworkResendRequest.newBuilder()
            .setHostedPlayers(true).setModerationState(true).setVoiceMuteRoster(true).build());
        assertThat(only(member, PayloadCase.NETWORK_RESEND).getNetworkResend())
            .isEqualTo(NetworkResendRequest.newBuilder().setHostedPlayers(true).build());
    }

    @Test
    void aSnapshotThatLostAPartKeepsTheEarlierPlacementsUntilItIsSentAgain() {
        RealtimeConnectionState core = voiceCore("proxy-instance");
        RealtimeConnectionState lobby = voiceMember("lobby-key", "lobby");
        hub.accept(core, placements(placement(TARGET, "lobby")));
        hub.accept(core, voiceRoster("e1", 1, 0, 1, permanentMute(TARGET)));
        hub.publishVoiceRosters();
        outbound.sent.clear();

        hub.accept(core, snapshotPart(true, false));
        for (int event = 0; event < NetworkLimits.HOSTED_PLAYER_EVENT_BURST; event++) {
            hub.accept(core, snapshotPart(false, false, placement(STAFF, "lobby")));
        }
        clock.advance(Duration.ofSeconds(1));
        hub.accept(core, snapshotPart(false, true));
        hub.publishVoiceRosters();
        assertThat(sentTo(lobby)).doesNotContain(PayloadCase.VOICE_MUTE_ROSTER);

        hub.accept(core, placements(placement(TARGET, "survival")));
        hub.publishVoiceRosters();
        assertThat(only(lobby, PayloadCase.VOICE_MUTE_ROSTER).getVoiceMuteRoster().getEntriesList()).isEmpty();
    }

    @Test
    void aMoveToAServerWithAnInvalidNameEndsTheOldPlacementAndKeepsTheRestOfTheReport() {
        RealtimeConnectionState core = voiceCore("proxy-instance");
        RealtimeConnectionState lobby = voiceMember("lobby-key", "lobby");
        RealtimeConnectionState survival = voiceMember("survival-key", "survival");
        hub.accept(core, placements(placement(TARGET, "lobby")));
        hub.accept(core, voiceRoster("e1", 1, 0, 1, permanentMute(TARGET), permanentMute(STAFF)));
        hub.publishVoiceRosters();
        outbound.sent.clear();

        hub.accept(core, snapshotPart(false, false, placement(TARGET, "mini games!"), placement(STAFF, "survival")));
        hub.publishVoiceRosters();

        assertThat(only(lobby, PayloadCase.VOICE_MUTE_ROSTER).getVoiceMuteRoster().getEntriesList()).isEmpty();
        assertThat(only(survival, PayloadCase.VOICE_MUTE_ROSTER).getVoiceMuteRoster().getEntriesList())
            .extracting(VoiceMuteEntry::getMinecraftUuid).containsExactly(STAFF);
    }

    private RealtimeConnectionState pagingMember(String name) {
        return join(principal(ServerRole.SERVER_ROLE_MEMBER, MinecraftCredential.instanceKey(), name + "-instance", name),
            Topic.TOPIC_NETWORK_MODERATION, Topic.TOPIC_NETWORK_MODERATION_PAGES);
    }

    private List<ModerationStateEvent> moderationTo(RealtimeConnectionState member) {
        return outbound.to(member.getConnectionId()).stream()
            .filter(envelope -> envelope.getPayloadCase() == PayloadCase.MODERATION_STATE)
            .map(RealtimeEnvelope::getModerationState)
            .toList();
    }

    private static List<String> frozenIn(List<ModerationStateEvent> states) {
        return states.stream().flatMap(state -> state.getFrozenList().stream()).map(FrozenPlayer::getMinecraftUuid).toList();
    }

    private static RealtimeEnvelope moderationPage(long revision, int page, int pageCount, int frozen) {
        ModerationStateEvent.Builder state = ModerationStateEvent.newBuilder()
            .setEpoch("e1").setRevision(revision).setPage(page).setPageCount(pageCount);
        for (int index = 0; index < frozen; index++) {
            state.addFrozen(FrozenPlayer.newBuilder().setMinecraftUuid(new UUID(page + 1L, index).toString()).setStaffUuid(STAFF)
                .setFrozenAt(1));
        }
        return RealtimeEnvelope.newBuilder().setModerationState(state).build();
    }

    private static RealtimeEnvelope voiceOffer(String requestId, String server) {
        return RealtimeEnvelope.newBuilder().setVoiceOfferQuery(VoiceOfferQuery.newBuilder().setRequestId(requestId)
            .setTargetUuid(TARGET).setReporterUuid(STAFF).setExpectedServer(server)).build();
    }

    private static RealtimeEnvelope voiceBufferQuery(String requestId, String server) {
        return RealtimeEnvelope.newBuilder().setVoiceBufferQuery(VoiceBufferQuery.newBuilder().setRequestId(requestId)
            .setTargetUuid(TARGET).setExpectedServer(server)).build();
    }

    private static RealtimeEnvelope voiceOfferAnswer(String requestId, boolean heard) {
        return RealtimeEnvelope.newBuilder().setVoiceOfferAnswer(VoiceOfferAnswer.newBuilder().setRequestId(requestId)
            .setHeard(heard)).build();
    }

    private static RealtimeEnvelope voiceCapture(String requestId, String server) {
        return RealtimeEnvelope.newBuilder().setVoiceCaptureRequest(VoiceCaptureRequest.newBuilder().setRequestId(requestId)
            .setTargetUuid(TARGET).setExpectedServer(server)
            .setRequesterKind(VoiceCaptureRequesterKind.VOICE_CAPTURE_REQUESTER_KIND_CORE)
            .setReason(VoiceCaptureReason.VOICE_CAPTURE_REASON_REPORT).setView(VoiceCaptureView.VOICE_CAPTURE_VIEW_REPORTER)
            .setReporterUuid(STAFF).setTicketId("forged")).build();
    }

    private RealtimeConnectionState voiceCore(String instanceId) {
        return join(principal(ServerRole.SERVER_ROLE_CORE, MinecraftCredential.instanceKey(), instanceId, "Proxy"),
            Topic.TOPIC_NETWORK_MEMBER_ACTIONS, Topic.TOPIC_NETWORK_VOICE);
    }

    private RealtimeConnectionState standaloneCore(String instanceId) {
        return join(principal(ServerRole.SERVER_ROLE_CORE, MinecraftCredential.instanceKey(), instanceId, "Paper"),
            Topic.TOPIC_NETWORK_VOICE);
    }

    private RealtimeConnectionState voiceMember(String keyId, String name) {
        when(serverKeys.findById(keyId)).thenReturn(Optional.of(new ServerKey(keyId, name, ServerKeyScope.BEHIND_PROXY, false,
            "l".repeat(64), "abcdefgh", null, Instant.EPOCH, null)));
        return join(principal(ServerRole.SERVER_ROLE_MEMBER, MinecraftCredential.serverKey(ServerKeyScope.BEHIND_PROXY, keyId, name),
            name + "-instance", name), Topic.TOPIC_NETWORK_MODERATION, Topic.TOPIC_NETWORK_VOICE);
    }

    private RealtimeConnectionState settingsMember(String name) {
        String keyId = name + "-key";
        when(serverKeys.findById(keyId)).thenReturn(Optional.of(new ServerKey(keyId, name, ServerKeyScope.BEHIND_PROXY, false,
            "l".repeat(64), "abcdefgh", null, Instant.EPOCH, null)));
        return settingsServer(ServerRole.SERVER_ROLE_MEMBER, MinecraftCredential.serverKey(ServerKeyScope.BEHIND_PROXY, keyId, name), name);
    }

    private RealtimeConnectionState settingsServer(ServerRole role, MinecraftCredential credential, String name) {
        return join(principal(role, credential, name + "-instance", name), Topic.TOPIC_MINECRAFT_FEATURE_SETTINGS);
    }

    private static RealtimeEnvelope hosted(String uuid) {
        return RealtimeEnvelope.newBuilder().setHostedPlayers(HostedPlayersEvent.newBuilder()
            .setReplace(true).setSnapshotComplete(true).addJoinedUuids(uuid).setOnlineCount(1)).build();
    }

    private static PlayerPlacement placement(String uuid, String server) {
        return PlayerPlacement.newBuilder().setMinecraftUuid(uuid).setServerName(server).build();
    }

    private static RealtimeEnvelope placements(PlayerPlacement... placements) {
        return snapshotPart(true, true, placements);
    }

    private static RealtimeEnvelope snapshotPart(boolean first, boolean last, PlayerPlacement... placements) {
        return RealtimeEnvelope.newBuilder().setHostedPlayers(HostedPlayersEvent.newBuilder()
            .setReplace(first).setSnapshotComplete(last).addAllPlacements(List.of(placements))
            .setOnlineCount(placements.length)).build();
    }

    private static VoiceMuteEntry mute(String uuid, long untilMs) {
        return VoiceMuteEntry.newBuilder().setMinecraftUuid(uuid).setUntilMs(untilMs).build();
    }

    private static RealtimeEnvelope chatMutes(long revision, List<String> mutedCommands, String... players) {
        VoiceMuteRosterEvent.Builder roster = VoiceMuteRosterEvent.newBuilder()
            .setEpoch("e1").setRevision(revision).setPageCount(1).addAllMutedCommands(mutedCommands);
        for (String player : players) {
            roster.addChatEntries(ChatMuteEntry.newBuilder().setMinecraftUuid(player));
        }
        return RealtimeEnvelope.newBuilder().setVoiceMuteRoster(roster).build();
    }

    private List<String> chatMutedOn(RealtimeConnectionState member) {
        return only(member, PayloadCase.VOICE_MUTE_ROSTER).getVoiceMuteRoster().getChatEntriesList().stream()
            .map(ChatMuteEntry::getMinecraftUuid).toList();
    }

    private static VoiceMuteEntry permanentMute(String uuid) {
        return VoiceMuteEntry.newBuilder().setMinecraftUuid(uuid).build();
    }

    private static RealtimeEnvelope voiceRoster(String epoch, long revision, int page, int pageCount, VoiceMuteEntry... entries) {
        return RealtimeEnvelope.newBuilder().setVoiceMuteRoster(VoiceMuteRosterEvent.newBuilder()
            .setEpoch(epoch).setRevision(revision).setPage(page).setPageCount(pageCount)
            .addAllEntries(List.of(entries))).build();
    }
}
