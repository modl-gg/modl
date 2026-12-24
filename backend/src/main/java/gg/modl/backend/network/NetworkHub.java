package gg.modl.backend.network;

import build.buf.protovalidate.Validator;
import build.buf.protovalidate.ValidatorFactory;
import build.buf.protovalidate.exceptions.ValidationException;
import com.google.protobuf.Message;
import gg.modl.backend.media.MediaKind;
import gg.modl.backend.realtime.auth.RealtimePrincipal;
import gg.modl.backend.realtime.lifecycle.RealtimeConnectionClosedEvent;
import gg.modl.backend.realtime.state.RealtimeConnectionState;
import gg.modl.backend.realtime.transport.RealtimeCloseStatuses;
import gg.modl.backend.serverkey.ServerKey;
import gg.modl.backend.serverkey.service.ServerKeyCache;
import gg.modl.proto.modl.v1.ErrorCode;
import gg.modl.proto.modl.v1.FeatureSettingsEvent;
import gg.modl.proto.modl.v1.HostedPlayersEvent;
import gg.modl.proto.modl.v1.MemberActionKind;
import gg.modl.proto.modl.v1.MemberActionRequest;
import gg.modl.proto.modl.v1.MemberActionResult;
import gg.modl.proto.modl.v1.MemberActionStatus;
import gg.modl.proto.modl.v1.ModerationStateEvent;
import gg.modl.proto.modl.v1.NetworkMember;
import gg.modl.proto.modl.v1.NetworkRosterEvent;
import gg.modl.proto.modl.v1.PlayerPlacement;
import gg.modl.proto.modl.v1.ProxyServersEvent;
import gg.modl.proto.modl.v1.RealtimeCloseCode;
import gg.modl.proto.modl.v1.RealtimeEnvelope;
import gg.modl.proto.modl.v1.RealtimeEnvelope.PayloadCase;
import gg.modl.proto.modl.v1.ReplayCaptureOutcome;
import gg.modl.proto.modl.v1.ReplayCaptureRequest;
import gg.modl.proto.modl.v1.ReplayCaptureResult;
import gg.modl.proto.modl.v1.ServerFeatureStatus;
import gg.modl.proto.modl.v1.StatWipePushEvent;
import gg.modl.proto.modl.v1.Topic;
import gg.modl.proto.modl.v1.VoiceCaptureOutcome;
import gg.modl.proto.modl.v1.VoiceCaptureRequest;
import gg.modl.proto.modl.v1.VoiceCaptureRequesterKind;
import gg.modl.proto.modl.v1.VoiceBufferRankRequest;
import gg.modl.proto.modl.v1.VoiceCaptureResult;
import gg.modl.proto.modl.v1.VoiceMuteRosterEvent;
import gg.modl.proto.modl.v1.VoiceBufferAnswer;
import gg.modl.proto.modl.v1.VoiceBufferQuery;
import gg.modl.proto.modl.v1.VoiceBufferStatus;
import gg.modl.proto.modl.v1.VoiceOfferAnswer;
import gg.modl.proto.modl.v1.VoiceOfferQuery;
import java.time.Clock;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.WebSocketSession;

@Slf4j
@Component
public class NetworkHub {
    private static final Set<PayloadCase> NETWORK_PAYLOADS = EnumSet.of(
        PayloadCase.MODERATION_STATE,
        PayloadCase.MEMBER_ACTION,
        PayloadCase.MEMBER_ACTION_RESULT,
        PayloadCase.REPLAY_CAPTURE_REQUEST,
        PayloadCase.REPLAY_CAPTURE_RESULT,
        PayloadCase.HOSTED_PLAYERS,
        PayloadCase.NETWORK_ROSTER,
        PayloadCase.PROXY_SERVERS,
        PayloadCase.STAT_WIPE_PUSH,
        PayloadCase.FEATURE_STATUS,
        PayloadCase.VOICE_MUTE_ROSTER,
        PayloadCase.VOICE_CAPTURE_REQUEST,
        PayloadCase.VOICE_CAPTURE_RESULT,
        PayloadCase.VOICE_OFFER_QUERY,
        PayloadCase.VOICE_OFFER_ANSWER,
        PayloadCase.VOICE_BUFFER_RANK,
        PayloadCase.VOICE_BUFFER_QUERY,
        PayloadCase.VOICE_BUFFER_ANSWER);
    private static final String FEATURE_SETTINGS_SLOT = "feature-settings";

    public enum Admission { ADMITTED, NETWORK_FULL, KEY_REVOKED }

    public enum Disposition { HANDLED, FORBIDDEN }

    private final Validator validator = ValidatorFactory.newBuilder().build();
    private final NetworkSessionRegistry registry;
    private final NetworkOutbound outbound;
    private final ModerationRelay moderation;
    private final HostedPlayerIndex hostedPlayers;
    private final PendingMemberActions pendingActions;
    private final CaptureRequests captures;
    private final StatWipeDeliveries statWipeDeliveries;
    private final ServerKeyCache serverKeys;
    private final FeatureSettingsSource featureSettings;
    private final NetworkVoiceRoster voiceRoster;
    private final NetworkWatchLists watchLists;
    private final PendingRoutes voiceOffers;
    private final PendingRoutes voiceBufferQueries;
    private final Clock clock;
    private final AtomicBoolean rosterChanged = new AtomicBoolean();
    private final Object featureSettingsLock = new Object();
    private volatile @Nullable FeatureSettingsEvent latestFeatureSettings;

    public NetworkHub(NetworkSessionRegistry registry, NetworkOutbound outbound, ModerationStateCache moderationStates,
                      HostedPlayerIndex hostedPlayers, PendingMemberActions pendingActions,
                      CaptureRequests captures, StatWipeDeliveries statWipeDeliveries,
                      ServerKeyCache serverKeys, FeatureSettingsSource featureSettings, NetworkVoiceRoster voiceRoster,
                      NetworkWatchLists watchLists, Clock clock) {
        this.registry = registry;
        this.outbound = outbound;
        this.moderation = new ModerationRelay(registry, outbound, moderationStates);
        this.hostedPlayers = hostedPlayers;
        this.pendingActions = pendingActions;
        this.captures = captures;
        this.statWipeDeliveries = statWipeDeliveries;
        this.serverKeys = serverKeys;
        this.featureSettings = featureSettings;
        this.voiceRoster = voiceRoster;
        this.watchLists = watchLists;
        this.voiceOffers = new PendingRoutes(clock, NetworkLimits.VOICE_OFFER_DEADLINE, NetworkLimits.PENDING_VOICE_OFFERS_PER_CORE);
        this.voiceBufferQueries = new PendingRoutes(clock, NetworkLimits.VOICE_OFFER_DEADLINE, NetworkLimits.PENDING_VOICE_OFFERS_PER_CORE);
        this.clock = clock;
    }

    public static boolean handles(PayloadCase payloadCase) {
        return NETWORK_PAYLOADS.contains(payloadCase);
    }

    public Admission admit(WebSocketSession socket, RealtimeConnectionState state, RealtimePrincipal principal) {
        NetworkSession session = new NetworkSession(socket, state, principal, clock);
        NetworkSessionRegistry.Registration registration = registry.register(session);
        if (!registration.admitted()) {
            log.warn("Refused a network connection from {}: the network already has its maximum of servers", session.name());
            return Admission.NETWORK_FULL;
        }
        String keyId = session.keyId();
        if (keyId != null) {
            Optional<ServerKey> key = serverKeys.findById(keyId);
            if (key.isEmpty()) {
                registry.remove(session.connectionId());
                return Admission.KEY_REVOKED;
            }
            session.initializeProxyCommandsGrant(key.get().allowProxyCommands());
        }
        registration.replaced().forEach(this::replace);
        return Admission.ADMITTED;
    }

    public void welcome(RealtimeConnectionState state) {
        registry.get(state.getConnectionId()).ifPresent(session -> {
            session.welcome();
            publishFeatureSettings(currentFeatureSettings(), () -> List.of(session));
            registry.whileRegistered(session.connectionId(), () -> {
                watchLists.welcomed(session);
                return true;
            });
            if (session.isCore()) {
                moderation.coreJoined(session);
                registry.whileRegistered(session.connectionId(), () -> {
                    voiceRoster.coreJoined(session);
                    return true;
                });
                sendRoster(session, rosterEvent());
                return;
            }
            moderation.memberWelcomed(session);
            registry.whileRegistered(session.connectionId(), () -> {
                voiceRoster.memberWelcomed(session);
                return true;
            });
            voiceRoster.publishIfChanged();
            rosterChanged.set(true);
        });
    }

    @EventListener
    public void onClosed(RealtimeConnectionClosedEvent event) {
        registry.remove(event.state().getConnectionId()).ifPresent(this::forgetSession);
    }

    public Disposition accept(RealtimeConnectionState state, RealtimeEnvelope envelope) {
        Optional<NetworkSession> found = registry.get(state.getConnectionId());
        if (found.isEmpty()) {
            return Disposition.HANDLED;
        }
        NetworkSession from = found.get();
        return switch (envelope.getPayloadCase()) {
            case MODERATION_STATE -> fromCore(from, () -> acceptModeration(from, envelope.getModerationState()));
            case MEMBER_ACTION -> fromMember(from, () -> acceptMemberAction(from, envelope.getMemberAction()));
            case MEMBER_ACTION_RESULT -> fromCore(from, () -> acceptMemberActionResult(from, envelope.getMemberActionResult()));
            case REPLAY_CAPTURE_REQUEST -> fromCore(from, () -> acceptCaptureRequest(from, envelope.getReplayCaptureRequest()));
            case REPLAY_CAPTURE_RESULT -> fromMember(from, () -> acceptCaptureResult(from, envelope.getReplayCaptureResult()));
            case HOSTED_PLAYERS -> acceptHostedPlayers(from, envelope.getHostedPlayers());
            case STAT_WIPE_PUSH -> fromCore(from, () -> acceptStatWipes(from, envelope.getStatWipePush()));
            case PROXY_SERVERS -> fromCore(from, () -> acceptProxyServers(from, envelope.getProxyServers()));
            case FEATURE_STATUS -> acceptFeatureStatus(from, envelope.getFeatureStatus());
            case VOICE_MUTE_ROSTER -> fromCore(from, () -> acceptVoiceRoster(from, envelope.getVoiceMuteRoster()));
            case VOICE_CAPTURE_REQUEST -> fromCore(from, () -> acceptVoiceCaptureRequest(from, envelope.getVoiceCaptureRequest()));
            case VOICE_CAPTURE_RESULT -> fromCaptureHost(from, () -> acceptVoiceCaptureResult(from, envelope.getVoiceCaptureResult()));
            case VOICE_OFFER_QUERY -> fromCore(from, () -> acceptVoiceOfferQuery(from, envelope.getVoiceOfferQuery()));
            case VOICE_OFFER_ANSWER -> fromMember(from, () -> acceptVoiceOfferAnswer(from, envelope.getVoiceOfferAnswer()));
            case VOICE_BUFFER_RANK -> fromCore(from, () -> acceptVoiceBufferRank(from, envelope.getVoiceBufferRank()));
            case VOICE_BUFFER_QUERY -> fromCore(from, () -> acceptVoiceBufferQuery(from, envelope.getVoiceBufferQuery()));
            case VOICE_BUFFER_ANSWER -> fromMember(from, () -> acceptVoiceBufferAnswer(from, envelope.getVoiceBufferAnswer()));
            default -> Disposition.FORBIDDEN;
        };
    }

    @EventListener
    public void onFeatureSettingsChanged(FeatureSettingsChanged changed) {
        publishFeatureSettings(withUnpublishedSections(changed.settings()),
            () -> Stream.concat(registry.cores().stream(), registry.members().stream()).toList());
    }

    public void revoke(ServerKey key) {
        closeForCredential(registry.usingKey(key.id()), "The server key was revoked", "Server key revoked", "server_key_revoked");
    }

    public void revokeInstanceKey() {
        closeForCredential(registry.usingInstanceKey(), "The API key was replaced", "API key replaced", "instance_key_replaced");
    }

    private void closeForCredential(List<NetworkSession> sessions, String message, String closeReason, String metricLabel) {
        for (NetworkSession session : sessions) {
            outbound.close(session, ErrorCode.ERROR_CODE_UNAUTHORIZED, message,
                RealtimeCloseStatuses.of(RealtimeCloseCode.REALTIME_CLOSE_CODE_AUTHENTICATION_FAILED, closeReason), metricLabel);
        }
    }

    public void refreshGrants(ServerKey key) {
        for (NetworkSession session : registry.usingKey(key.id())) {
            session.changeProxyCommandsGrant(key.allowProxyCommands());
        }
    }

    @Scheduled(initialDelayString = "PT5S", fixedDelayString = "PT5S")
    public void sweep() {
        pendingActions.expire();
        for (CaptureRequests.Pending timedOut : captures.expire()) {
            answerUnfinished(timedOut, ReplayCaptureOutcome.REPLAY_CAPTURE_OUTCOME_TIMED_OUT,
                VoiceCaptureOutcome.VOICE_CAPTURE_OUTCOME_TIMED_OUT);
        }
        voiceOffers.expire().forEach(this::answerNotHeard);
        voiceBufferQueries.expire().forEach(this::answerNotBuffered);
        moderation.retireDue();
    }

    @Scheduled(initialDelayString = "PT1S", fixedDelayString = "PT1S")
    public void requestLostReports() {
        Stream.concat(registry.cores().stream(), registry.members().stream()).forEach(session -> session.lostReports().takeDue()
            .ifPresent(request -> outbound.send(session, RealtimeEnvelope.newBuilder().setNetworkResend(request).build())));
    }

    public void messageDropped(RealtimeConnectionState state) {
        registry.get(state.getConnectionId()).ifPresent(session -> {
            session.lostReports().add(NetworkReport.HOSTED_PLAYERS);
            if (session.isCore()) {
                session.lostReports().add(NetworkReport.MODERATION_STATE);
                session.lostReports().add(NetworkReport.VOICE_MUTE_ROSTER);
            }
        });
    }

    @Scheduled(initialDelayString = "PT1S", fixedDelayString = "PT1S")
    public void publishRosterIfChanged() {
        if (!rosterChanged.getAndSet(false)) {
            return;
        }
        NetworkRosterEvent roster = rosterEvent();
        registry.cores().forEach(core -> sendRoster(core, roster));
    }

    @Scheduled(initialDelayString = "PT1S", fixedDelayString = "PT1S")
    public void publishVoiceRosters() {
        voiceRoster.publishIfChanged();
    }

    private void replace(NetworkSession older) {
        log.warn("Another server connected to the modl network as {}; closed the older connection", older.name());
        outbound.end(older, RealtimeCloseStatuses.of(RealtimeCloseCode.REALTIME_CLOSE_CODE_SESSION_REPLACED,
            "Another server connected as " + older.name()), "session_replaced");
    }

    private Disposition fromCore(NetworkSession from, Runnable handler) {
        if (!from.isCore() || !from.holdsFullCredential()) {
            return Disposition.FORBIDDEN;
        }
        handler.run();
        return Disposition.HANDLED;
    }

    private Disposition fromMember(NetworkSession from, Runnable handler) {
        if (!from.isMember()) {
            return Disposition.FORBIDDEN;
        }
        handler.run();
        return Disposition.HANDLED;
    }

    private Disposition fromCaptureHost(NetworkSession from, Runnable handler) {
        return from.isMember() ? fromMember(from, handler) : fromCore(from, handler);
    }

    private void acceptModeration(NetworkSession core, ModerationStateEvent submitted) {
        if (withinRate(core, core.rates().moderationPages(), NetworkReport.MODERATION_STATE) && isValid(submitted)) {
            moderation.accept(core, submitted);
        }
    }

    private static boolean withinRate(NetworkSession from, RateBucket rate, NetworkReport report) {
        if (rate.tryAcquire()) {
            return true;
        }
        from.lostReports().add(report);
        return false;
    }

    private void acceptMemberAction(NetworkSession member, MemberActionRequest submitted) {
        if (!isValid(submitted)) {
            answerMember(member, submitted.getRequestId(), MemberActionStatus.MEMBER_ACTION_STATUS_INVALID, actorOf(submitted));
            return;
        }
        boolean proxyCommand = submitted.getKind() == MemberActionKind.MEMBER_ACTION_KIND_PROXY_COMMAND;
        if (!member.rates().memberActions().tryAcquire()
            || (proxyCommand && !member.rates().proxyCommands().tryAcquire())) {
            answerMember(member, submitted.getRequestId(), MemberActionStatus.MEMBER_ACTION_STATUS_RATE_LIMITED, actorOf(submitted));
            return;
        }
        if (proxyCommand && !member.proxyCommandsGranted()) {
            answerMember(member, submitted.getRequestId(), MemberActionStatus.MEMBER_ACTION_STATUS_NOT_PERMITTED, actorOf(submitted));
            return;
        }
        MemberActionRequest stamped = submitted.toBuilder()
            .setMemberName(member.name())
            .setMemberInstanceId(member.instanceId())
            .setProxyCommandGranted(member.proxyCommandsGranted())
            .build();
        Optional<NetworkSession> core = coreFor(actorOf(submitted));
        if (core.isEmpty()) {
            answerMember(member, submitted.getRequestId(), MemberActionStatus.MEMBER_ACTION_STATUS_NO_CORE, actorOf(submitted));
            return;
        }
        if (!core.get().rates().forwardedActions().tryAcquire()
            || !pendingActions.track(submitted.getRequestId(), member.connectionId(), core.get().connectionId(), actorOf(submitted))) {
            answerMember(member, submitted.getRequestId(), MemberActionStatus.MEMBER_ACTION_STATUS_RATE_LIMITED, actorOf(submitted));
            return;
        }
        outbound.send(core.get(), RealtimeEnvelope.newBuilder().setMemberAction(stamped).build());
    }

    private Optional<NetworkSession> coreFor(@Nullable String actorUuid) {
        List<NetworkSession> candidates = registry.cores().stream()
            .filter(core -> core.subscribedTo(Topic.TOPIC_NETWORK_MEMBER_ACTIONS))
            .toList();
        if (actorUuid != null) {
            Optional<String> hosting = hostedPlayers.coreHosting(actorUuid,
                candidates.stream().map(NetworkSession::connectionId).toList());
            if (hosting.isPresent()) {
                return registry.get(hosting.get());
            }
        }
        return candidates.size() == 1 ? Optional.of(candidates.get(0)) : Optional.empty();
    }

    private void acceptMemberActionResult(NetworkSession core, MemberActionResult result) {
        if (!isValid(result)) {
            return;
        }
        pendingActions.complete(result.getRequestId(), core.connectionId())
            .ifPresent(pending -> registry.get(pending.memberConnectionId())
                .ifPresent(member -> answerMember(member, pending.requestId(), result.getStatus(), pending.actorUuid())));
    }

    private void answerMember(NetworkSession member, String requestId, MemberActionStatus status, @Nullable String actorUuid) {
        if (requestId.isEmpty()) {
            return;
        }
        MemberActionResult.Builder result = MemberActionResult.newBuilder().setRequestId(requestId).setStatus(status);
        if (actorUuid != null) {
            result.setActorUuid(actorUuid);
        }
        outbound.send(member, RealtimeEnvelope.newBuilder().setMemberActionResult(result).build());
    }

    @Nullable
    private static String actorOf(MemberActionRequest request) {
        return request.hasActorUuid() ? request.getActorUuid() : null;
    }

    private void acceptCaptureRequest(NetworkSession core, ReplayCaptureRequest submitted) {
        if (!isValid(submitted) || !core.rates().captureRequests().tryAcquire()) {
            answerCapture(core.connectionId(), submitted.getRequestId(), ReplayCaptureOutcome.REPLAY_CAPTURE_OUTCOME_ERROR);
            return;
        }
        Optional<NetworkSession> member = submitted.hasExpectedServer()
            ? registry.memberNamed(submitted.getExpectedServer())
                .filter(candidate -> candidate.subscribedTo(Topic.TOPIC_NETWORK_REPLAY_CAPTURE))
            : Optional.empty();
        if (member.isEmpty()) {
            answerCapture(core.connectionId(), submitted.getRequestId(), ReplayCaptureOutcome.REPLAY_CAPTURE_OUTCOME_NO_MEMBER);
            return;
        }
        if (!captures.track(CaptureRequests.Request.fromCore(MediaKind.REPLAY, submitted.getRequestId(), core, member.get(),
            submitted.getTargetUuid()))) {
            answerCapture(core.connectionId(), submitted.getRequestId(), ReplayCaptureOutcome.REPLAY_CAPTURE_OUTCOME_ERROR);
            return;
        }
        ReplayCaptureRequest stamped = submitted.toBuilder().setRequesterInstanceId(core.instanceId()).build();
        outbound.send(member.get(), RealtimeEnvelope.newBuilder().setReplayCaptureRequest(stamped).build());
    }

    private void acceptCaptureResult(NetworkSession member, ReplayCaptureResult result) {
        if (!isValid(result)) {
            return;
        }
        captures.complete(result.getRequestId(), member.connectionId(), MediaKind.REPLAY)
            .flatMap(pending -> coreOf(pending.request()))
            .ifPresent(core -> outbound.send(core, RealtimeEnvelope.newBuilder().setReplayCaptureResult(result).build()));
    }

    public Optional<String> requestBackendVoiceCapture(BackendVoiceCapture capture) {
        Optional<NetworkSession> host = watchLists.hostOf(capture.targetUuid())
            .filter(candidate -> candidate.subscribedTo(Topic.TOPIC_NETWORK_VOICE));
        if (host.isEmpty()) {
            return Optional.empty();
        }
        String requestId = UUID.randomUUID().toString();
        if (!captures.track(CaptureRequests.Request.fromBackend(requestId, host.get(), capture.targetUuid(), capture.ticketId()))) {
            return Optional.empty();
        }
        VoiceCaptureRequest request = capture.toRequest(requestId, host.get().name());
        if (!isValid(request)) {
            captures.complete(requestId, host.get().connectionId(), MediaKind.VOICE);
            return Optional.empty();
        }
        outbound.send(host.get(), RealtimeEnvelope.newBuilder().setVoiceCaptureRequest(request).build());
        return Optional.of(requestId);
    }

    private void acceptVoiceCaptureRequest(NetworkSession core, VoiceCaptureRequest submitted) {
        if (!isValid(submitted) || !core.rates().voiceCaptureRequests().tryAcquire()) {
            answerVoiceCapture(core.connectionId(), submitted.getRequestId(), VoiceCaptureOutcome.VOICE_CAPTURE_OUTCOME_FAILED);
            return;
        }
        Optional<NetworkSession> member = submitted.hasExpectedServer()
            ? voiceMemberNamed(submitted.getExpectedServer())
            : Optional.empty();
        if (member.isEmpty()) {
            answerVoiceCapture(core.connectionId(), submitted.getRequestId(), VoiceCaptureOutcome.VOICE_CAPTURE_OUTCOME_NO_SERVER_CONNECTED);
            return;
        }
        if (!captures.track(CaptureRequests.Request.fromCore(MediaKind.VOICE, submitted.getRequestId(), core, member.get(),
            submitted.getTargetUuid()))) {
            answerVoiceCapture(core.connectionId(), submitted.getRequestId(), VoiceCaptureOutcome.VOICE_CAPTURE_OUTCOME_FAILED);
            return;
        }
        VoiceCaptureRequest stamped = submitted.toBuilder()
            .setRequesterKind(VoiceCaptureRequesterKind.VOICE_CAPTURE_REQUESTER_KIND_CORE)
            .setRequesterInstanceId(core.instanceId())
            .clearTicketId()
            .build();
        outbound.send(member.get(), RealtimeEnvelope.newBuilder().setVoiceCaptureRequest(stamped).build());
    }

    private void acceptVoiceCaptureResult(NetworkSession member, VoiceCaptureResult result) {
        if (!isValid(result)) {
            return;
        }
        captures.complete(result.getRequestId(), member.connectionId(), MediaKind.VOICE).ifPresent(pending ->
            coreOf(pending.request()).ifPresent(core -> outbound.send(core, RealtimeEnvelope.newBuilder()
                .setVoiceCaptureResult(withGrantedClip(result, member, pending.request())).build())));
    }

    private VoiceCaptureResult withGrantedClip(VoiceCaptureResult result, NetworkSession member, CaptureRequests.Request request) {
        if (!result.hasClipId() || captures.grantedTo(result.getClipId(), member.name(), request.targetUuid())) {
            return result;
        }
        return VoiceCaptureResult.newBuilder().setRequestId(result.getRequestId())
            .setOutcome(VoiceCaptureOutcome.VOICE_CAPTURE_OUTCOME_FAILED).build();
    }

    private void acceptVoiceOfferQuery(NetworkSession core, VoiceOfferQuery query) {
        if (!isValid(query) || !core.rates().voiceQueries().tryAcquire()) {
            answerNotHeard(core.connectionId(), query.getRequestId());
            return;
        }
        Optional<NetworkSession> member = voiceMemberNamed(query.getExpectedServer());
        if (member.isEmpty() || !voiceOffers.track(query.getRequestId(), core.connectionId(), member.get().connectionId())) {
            answerNotHeard(core.connectionId(), query.getRequestId());
            return;
        }
        outbound.send(member.get(), RealtimeEnvelope.newBuilder().setVoiceOfferQuery(query).build());
    }

    private void acceptVoiceOfferAnswer(NetworkSession member, VoiceOfferAnswer answer) {
        if (!isValid(answer)) {
            return;
        }
        voiceOffers.answered(answer.getRequestId(), member.connectionId())
            .flatMap(route -> registry.get(route.requesterConnectionId()))
            .ifPresent(core -> outbound.send(core, RealtimeEnvelope.newBuilder().setVoiceOfferAnswer(answer).build()));
    }

    private void acceptVoiceBufferRank(NetworkSession core, VoiceBufferRankRequest request) {
        if (!isValid(request) || !core.rates().voiceQueries().tryAcquire()) {
            return;
        }
        voiceMemberNamed(request.getExpectedServer())
            .ifPresent(member -> outbound.send(member, RealtimeEnvelope.newBuilder().setVoiceBufferRank(request).build()));
    }

    private void acceptVoiceBufferQuery(NetworkSession core, VoiceBufferQuery query) {
        if (!isValid(query) || !core.rates().voiceQueries().tryAcquire()) {
            answerNotBuffered(core.connectionId(), query.getRequestId());
            return;
        }
        Optional<NetworkSession> member = voiceMemberNamed(query.getExpectedServer());
        if (member.isEmpty() || !voiceBufferQueries.track(query.getRequestId(), core.connectionId(), member.get().connectionId())) {
            answerNotBuffered(core.connectionId(), query.getRequestId());
            return;
        }
        outbound.send(member.get(), RealtimeEnvelope.newBuilder().setVoiceBufferQuery(query).build());
    }

    private void acceptVoiceBufferAnswer(NetworkSession member, VoiceBufferAnswer answer) {
        if (!isValid(answer)) {
            return;
        }
        voiceBufferQueries.answered(answer.getRequestId(), member.connectionId())
            .flatMap(route -> registry.get(route.requesterConnectionId()))
            .ifPresent(core -> outbound.send(core, RealtimeEnvelope.newBuilder().setVoiceBufferAnswer(answer).build()));
    }

    private void answerNotBuffered(PendingRoutes.Route route) {
        answerNotBuffered(route.requesterConnectionId(), route.requestId());
    }

    private void answerNotBuffered(String coreConnectionId, String requestId) {
        if (requestId.isEmpty()) {
            return;
        }
        registry.get(coreConnectionId).ifPresent(core -> outbound.send(core, RealtimeEnvelope.newBuilder()
            .setVoiceBufferAnswer(VoiceBufferAnswer.newBuilder().setRequestId(requestId)
                .setStatus(VoiceBufferStatus.VOICE_BUFFER_STATUS_NOT_BUFFERED))
            .build()));
    }

    private Optional<NetworkSession> voiceMemberNamed(String serverName) {
        return registry.memberNamed(serverName).filter(candidate -> candidate.subscribedTo(Topic.TOPIC_NETWORK_VOICE));
    }

    private void answerNotHeard(PendingRoutes.Route route) {
        answerNotHeard(route.requesterConnectionId(), route.requestId());
    }

    private void answerNotHeard(String coreConnectionId, String requestId) {
        if (requestId.isEmpty()) {
            return;
        }
        registry.get(coreConnectionId).ifPresent(core -> outbound.send(core, RealtimeEnvelope.newBuilder()
            .setVoiceOfferAnswer(VoiceOfferAnswer.newBuilder().setRequestId(requestId).setHeard(false))
            .build()));
    }

    private Optional<NetworkSession> coreOf(CaptureRequests.Request request) {
        String coreConnectionId = request.coreConnectionId();
        return coreConnectionId == null ? Optional.empty() : registry.get(coreConnectionId);
    }

    private void answerUnfinished(CaptureRequests.Pending pending, ReplayCaptureOutcome replay, VoiceCaptureOutcome voice) {
        String coreConnectionId = pending.request().coreConnectionId();
        if (coreConnectionId == null) {
            return;
        }
        switch (pending.request().kind()) {
            case REPLAY -> answerCapture(coreConnectionId, pending.requestId(), replay);
            case VOICE -> answerVoiceCapture(coreConnectionId, pending.requestId(), voice);
        }
    }

    private void answerVoiceCapture(String coreConnectionId, String requestId, VoiceCaptureOutcome outcome) {
        if (requestId.isEmpty()) {
            return;
        }
        registry.get(coreConnectionId).ifPresent(core -> outbound.send(core, RealtimeEnvelope.newBuilder()
            .setVoiceCaptureResult(VoiceCaptureResult.newBuilder().setRequestId(requestId).setOutcome(outcome))
            .build()));
    }

    private void answerCapture(String coreConnectionId, String requestId, ReplayCaptureOutcome outcome) {
        if (requestId.isEmpty()) {
            return;
        }
        registry.get(coreConnectionId).ifPresent(core -> outbound.send(core, RealtimeEnvelope.newBuilder()
            .setReplayCaptureResult(ReplayCaptureResult.newBuilder().setRequestId(requestId).setOutcome(outcome))
            .build()));
    }

    private Disposition acceptHostedPlayers(NetworkSession from, HostedPlayersEvent event) {
        if (from.isMember() && (event.getJoinedUuidsCount() > 0 || event.getLeftUuidsCount() > 0 || event.getPlacementsCount() > 0)) {
            return Disposition.FORBIDDEN;
        }
        if (!withinRate(from, from.rates().hostedPlayers(), NetworkReport.HOSTED_PLAYERS)) {
            return Disposition.HANDLED;
        }
        readable(event).ifPresentOrElse(report -> applyHostedPlayers(from, report),
            () -> from.lostReports().hostedPlayersUnreadable());
        return Disposition.HANDLED;
    }

    private void applyHostedPlayers(NetworkSession from, HostedPlayersReport report) {
        if (from.isCore()) {
            HostedPlayersEvent event = from.lostReports().withoutFalseCompletion(report.event());
            registry.whileRegistered(from.connectionId(), () -> {
                hostedPlayers.apply(from.connectionId(), event);
                voiceRoster.acceptPlacements(from, event, report.unplacedUuids());
                return true;
            });
        }
        if (from.reportOnlinePlayers(report.event().getOnlineCount()) && from.isMember()) {
            rosterChanged.set(true);
        }
    }

    private Optional<HostedPlayersReport> readable(HostedPlayersEvent submitted) {
        if (isValid(submitted)) {
            return Optional.of(new HostedPlayersReport(submitted, List.of()));
        }
        Map<Boolean, List<PlayerPlacement>> valid = submitted.getPlacementsList().stream()
            .collect(Collectors.partitioningBy(this::isValid));
        HostedPlayersEvent placed = submitted.toBuilder().clearPlacements().addAllPlacements(valid.get(true)).build();
        List<String> unplaced = valid.get(false).stream().map(PlayerPlacement::getMinecraftUuid).toList();
        return !unplaced.isEmpty() && isValid(placed) ? Optional.of(new HostedPlayersReport(placed, unplaced)) : Optional.empty();
    }

    private void acceptVoiceRoster(NetworkSession core, VoiceMuteRosterEvent page) {
        if (!withinRate(core, core.rates().voiceRosterPages(), NetworkReport.VOICE_MUTE_ROSTER) || !isValid(page)) {
            return;
        }
        registry.whileRegistered(core.connectionId(), () -> {
            voiceRoster.acceptRoster(core, page);
            return true;
        });
    }

    private void acceptStatWipes(NetworkSession core, StatWipePushEvent event) {
        if (event.getStatWipesCount() == 0 || !isValid(event) || !core.rates().statWipePushes().tryAcquire()) {
            return;
        }
        byte[] payload = outbound.prepare(RealtimeEnvelope.newBuilder().setStatWipePush(event).build());
        List<NetworkSession> members = registry.members();
        List<String> memberNames = members.stream().map(NetworkSession::name).toList();
        event.getStatWipesList().forEach(wipe -> statWipeDeliveries.delivered(wipe.getPunishmentId(), memberNames));
        members.forEach(member -> outbound.send(member, payload));
    }

    private void acceptProxyServers(NetworkSession core, ProxyServersEvent event) {
        if (!isValid(event) || !core.rates().proxyServers().tryAcquire()) {
            return;
        }
        core.reportProxyServers(event.getServersList().stream()
            .map(server -> new ProxyServer(server.getName(), server.getAddress()))
            .toList());
    }

    private Disposition acceptFeatureStatus(NetworkSession from, ServerFeatureStatus reported) {
        if (isValid(reported) && from.rates().featureStatus().tryAcquire()) {
            from.reportFeatures(FeatureStatus.of(reported));
        }
        return Disposition.HANDLED;
    }

    private @Nullable FeatureSettingsEvent currentFeatureSettings() {
        try {
            return featureSettings.current();
        } catch (RuntimeException e) {
            log.warn("Could not read the feature settings for a welcomed server, it gets the last known ones", e);
            return null;
        }
    }

    private FeatureSettingsEvent withUnpublishedSections(FeatureSettingsEvent changed) {
        if (latestFeatureSettings != null) {
            return changed;
        }
        FeatureSettingsEvent current = currentFeatureSettings();
        return current != null ? FeatureSettingsSections.newest(current, changed) : changed;
    }

    private void publishFeatureSettings(@Nullable FeatureSettingsEvent candidate, Supplier<List<NetworkSession>> targets) {
        synchronized (featureSettingsLock) {
            FeatureSettingsEvent known = latestFeatureSettings;
            FeatureSettingsEvent newest = candidate != null ? FeatureSettingsSections.newest(known, candidate) : known;
            if (newest == null) {
                return;
            }
            latestFeatureSettings = newest;
            byte[] payload = outbound.prepare(RealtimeEnvelope.newBuilder().setFeatureSettings(newest).build());
            targets.get().forEach(session -> sendFeatureSettings(session, payload));
        }
    }

    private void sendFeatureSettings(NetworkSession session, byte[] payload) {
        if (session.subscribedTo(Topic.TOPIC_MINECRAFT_FEATURE_SETTINGS)) {
            outbound.sendLatest(session, FEATURE_SETTINGS_SLOT, payload);
        }
    }

    private void forgetSession(NetworkSession session) {
        watchLists.closed(session.connectionId());
        if (session.isCore()) {
            moderation.coreClosed(session.connectionId());
            hostedPlayers.forget(session.connectionId());
            voiceRoster.coreClosed(session.connectionId());
            captures.coreClosed(session.connectionId());
            captures.hostClosed(session.connectionId());
            voiceOffers.requesterClosed(session.connectionId());
            voiceBufferQueries.requesterClosed(session.connectionId());
            for (PendingMemberActions.Pending orphaned : pendingActions.coreClosed(session.connectionId())) {
                registry.get(orphaned.memberConnectionId()).ifPresent(member -> answerMember(member, orphaned.requestId(),
                    MemberActionStatus.MEMBER_ACTION_STATUS_NO_CORE, orphaned.actorUuid()));
            }
            return;
        }
        pendingActions.memberClosed(session.connectionId());
        voiceRoster.memberClosed(session.connectionId());
        voiceOffers.responderClosed(session.connectionId()).forEach(this::answerNotHeard);
        voiceBufferQueries.responderClosed(session.connectionId()).forEach(this::answerNotBuffered);
        for (CaptureRequests.Pending orphaned : captures.hostClosed(session.connectionId())) {
            answerUnfinished(orphaned, ReplayCaptureOutcome.REPLAY_CAPTURE_OUTCOME_MEMBER_DISCONNECTED,
                VoiceCaptureOutcome.VOICE_CAPTURE_OUTCOME_NO_SERVER_CONNECTED);
        }
        rosterChanged.set(true);
    }

    private NetworkRosterEvent rosterEvent() {
        NetworkRosterEvent.Builder roster = NetworkRosterEvent.newBuilder();
        for (NetworkSession member : registry.members()) {
            roster.addMembers(NetworkMember.newBuilder()
                .setInstanceId(member.instanceId())
                .setName(member.name())
                .setRole(member.role())
                .setPluginVersion(member.pluginVersion())
                .setOnlinePlayers(member.onlinePlayers()));
        }
        return roster.build();
    }

    private void sendRoster(NetworkSession core, NetworkRosterEvent roster) {
        if (core.subscribedTo(Topic.TOPIC_NETWORK_ROSTER)) {
            outbound.send(core, RealtimeEnvelope.newBuilder().setNetworkRoster(roster).build());
        }
    }

    private record HostedPlayersReport(HostedPlayersEvent event, List<String> unplacedUuids) {
    }

    private boolean isValid(Message message) {
        try {
            return validator.validate(message).isSuccess();
        } catch (ValidationException invalidRules) {
            log.warn("Could not validate a {} from a network connection", message.getDescriptorForType().getName(), invalidRules);
            return false;
        }
    }
}
