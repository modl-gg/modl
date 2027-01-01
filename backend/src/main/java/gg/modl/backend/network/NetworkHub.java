package gg.modl.backend.network;

import gg.modl.backend.realtime.auth.RealtimePrincipal;
import gg.modl.backend.realtime.lifecycle.RealtimeConnectionClosedEvent;
import gg.modl.backend.realtime.state.RealtimeConnectionState;
import gg.modl.backend.realtime.transport.RealtimeCloseStatuses;
import gg.modl.backend.serverkey.ServerKey;
import gg.modl.backend.serverkey.service.ServerKeyCache;
import gg.modl.backend.update.compat.PluginTargetChanged;
import gg.modl.backend.update.compat.PluginTargets;
import gg.modl.proto.modl.v1.ErrorCode;
import gg.modl.proto.modl.v1.FeatureSettingsEvent;
import gg.modl.proto.modl.v1.HostedPlayersEvent;
import gg.modl.proto.modl.v1.ModerationStateEvent;
import gg.modl.proto.modl.v1.NetworkMember;
import gg.modl.proto.modl.v1.NetworkRosterEvent;
import gg.modl.proto.modl.v1.PlayerPlacement;
import gg.modl.proto.modl.v1.ProxyServersEvent;
import gg.modl.proto.modl.v1.RealtimeCloseCode;
import gg.modl.proto.modl.v1.RealtimeEnvelope;
import gg.modl.proto.modl.v1.RealtimeEnvelope.PayloadCase;
import gg.modl.proto.modl.v1.ServerFeatureStatus;
import gg.modl.proto.modl.v1.ServerUpdateReport;
import gg.modl.proto.modl.v1.StatWipePushEvent;
import gg.modl.proto.modl.v1.Topic;
import gg.modl.proto.modl.v1.VoiceMuteRosterEvent;
import java.time.Clock;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;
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
        PayloadCase.VOICE_BUFFER_ANSWER,
        PayloadCase.SERVER_UPDATE_REPORT);
    private static final String FEATURE_SETTINGS_SLOT = "feature-settings";
    private static final String UPDATE_TARGET_SLOT = "server-update-target";

    public enum Admission { ADMITTED, NETWORK_FULL, KEY_REVOKED, CLOSED }

    public enum Disposition { HANDLED, FORBIDDEN }

    private final MessageRules rules = new MessageRules();
    private final NetworkSessionRegistry registry;
    private final NetworkOutbound outbound;
    private final ModerationRelay moderation;
    private final HostedPlayerIndex hostedPlayers;
    private final MemberActionRelay memberActions;
    private final CaptureRelay captures;
    private final VoiceQueryRelay voiceQueries;
    private final StatWipeDeliveries statWipeDeliveries;
    private final ServerKeyCache serverKeys;
    private final FeatureSettingsSource featureSettings;
    private final NetworkVoiceRoster voiceRoster;
    private final NetworkWatchLists watchLists;
    private final PluginTargets pluginTargets;
    private final Clock clock;
    private final AtomicBoolean rosterChanged = new AtomicBoolean();
    private final Object featureSettingsLock = new Object();
    private final Object updateTargetLock = new Object();
    private volatile @Nullable FeatureSettingsEvent latestFeatureSettings;

    public NetworkHub(NetworkSessionRegistry registry, NetworkOutbound outbound, ModerationStateCache moderationStates,
                      HostedPlayerIndex hostedPlayers, CaptureRequests captureRequests, StatWipeDeliveries statWipeDeliveries,
                      ServerKeyCache serverKeys, FeatureSettingsSource featureSettings, NetworkVoiceRoster voiceRoster,
                      NetworkWatchLists watchLists, PluginTargets pluginTargets, Clock clock) {
        this.registry = registry;
        this.outbound = outbound;
        this.moderation = new ModerationRelay(registry, outbound, moderationStates);
        this.hostedPlayers = hostedPlayers;
        this.memberActions = new MemberActionRelay(registry, outbound, hostedPlayers, rules, clock);
        this.captures = new CaptureRelay(registry, outbound, watchLists, captureRequests, rules);
        this.voiceQueries = new VoiceQueryRelay(registry, outbound, rules, clock);
        this.statWipeDeliveries = statWipeDeliveries;
        this.serverKeys = serverKeys;
        this.featureSettings = featureSettings;
        this.voiceRoster = voiceRoster;
        this.watchLists = watchLists;
        this.pluginTargets = pluginTargets;
        this.clock = clock;
    }

    public static boolean handles(PayloadCase payloadCase) {
        return NETWORK_PAYLOADS.contains(payloadCase);
    }

    public Admission admit(WebSocketSession socket, RealtimeConnectionState state, RealtimePrincipal principal) {
        NetworkSession session = new NetworkSession(socket, state, principal, clock);
        NetworkSessionRegistry.Registration registration = registry.register(session);
        switch (registration.outcome()) {
            case FULL -> {
                log.warn("Refused a network connection from {}: the network already has its maximum of servers", session.name());
                return Admission.NETWORK_FULL;
            }
            case CLOSED -> {
                return Admission.CLOSED;
            }
            case ADMITTED -> {
            }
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
            publishUpdateTarget(() -> List.of(session));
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
            case MEMBER_ACTION -> fromMember(from, () -> memberActions.request(from, envelope.getMemberAction()));
            case MEMBER_ACTION_RESULT -> fromCore(from, () -> memberActions.result(from, envelope.getMemberActionResult()));
            case REPLAY_CAPTURE_REQUEST -> fromCore(from, () -> captures.requestReplay(from, envelope.getReplayCaptureRequest()));
            case REPLAY_CAPTURE_RESULT -> fromMember(from, () -> captures.replayResult(from, envelope.getReplayCaptureResult()));
            case HOSTED_PLAYERS -> acceptHostedPlayers(from, envelope.getHostedPlayers());
            case STAT_WIPE_PUSH -> fromCore(from, () -> acceptStatWipes(from, envelope.getStatWipePush()));
            case PROXY_SERVERS -> fromCore(from, () -> acceptProxyServers(from, envelope.getProxyServers()));
            case FEATURE_STATUS -> acceptFeatureStatus(from, envelope.getFeatureStatus());
            case VOICE_MUTE_ROSTER -> fromCore(from, () -> acceptVoiceRoster(from, envelope.getVoiceMuteRoster()));
            case VOICE_CAPTURE_REQUEST -> fromCore(from, () -> captures.requestVoice(from, envelope.getVoiceCaptureRequest()));
            case VOICE_CAPTURE_RESULT -> fromCaptureHost(from, () -> captures.voiceResult(from, envelope.getVoiceCaptureResult()));
            case VOICE_OFFER_QUERY -> fromCore(from, () -> voiceQueries.offer(from, envelope.getVoiceOfferQuery()));
            case VOICE_OFFER_ANSWER -> fromMember(from, () -> voiceQueries.offerAnswer(from, envelope.getVoiceOfferAnswer()));
            case VOICE_BUFFER_RANK -> fromCore(from, () -> voiceQueries.bufferRank(from, envelope.getVoiceBufferRank()));
            case VOICE_BUFFER_QUERY -> fromCore(from, () -> voiceQueries.bufferQuery(from, envelope.getVoiceBufferQuery()));
            case VOICE_BUFFER_ANSWER -> fromMember(from, () -> voiceQueries.bufferAnswer(from, envelope.getVoiceBufferAnswer()));
            case SERVER_UPDATE_REPORT -> acceptUpdateReport(from, envelope.getServerUpdateReport());
            default -> Disposition.FORBIDDEN;
        };
    }

    @EventListener
    public void onFeatureSettingsChanged(FeatureSettingsChanged changed) {
        publishFeatureSettings(withUnpublishedSections(changed.settings()), this::everySession);
    }

    @EventListener(PluginTargetChanged.class)
    public void onPluginTargetChanged() {
        publishUpdateTarget(this::everySession);
    }

    private List<NetworkSession> everySession() {
        return Stream.concat(registry.cores().stream(), registry.members().stream()).toList();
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
        memberActions.expire();
        captures.expire();
        voiceQueries.expire();
        moderation.retireDue();
    }

    @Scheduled(initialDelayString = "PT1S", fixedDelayString = "PT1S")
    public void requestLostReports() {
        everySession().forEach(session -> session.lostReports().takeDue()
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
        if (withinRate(core, core.rates().moderationPages(), NetworkReport.MODERATION_STATE) && rules.accepts(submitted)) {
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

    public Optional<String> requestBackendVoiceCapture(BackendVoiceCapture capture) {
        return captures.requestBackendVoice(capture);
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
        if (rules.accepts(submitted)) {
            return Optional.of(new HostedPlayersReport(submitted, List.of()));
        }
        List<PlayerPlacement> placeable = submitted.getPlacementsList().stream().filter(rules::accepts).toList();
        HostedPlayersEvent placed = submitted.toBuilder().clearPlacements().addAllPlacements(placeable).build();
        List<String> unplaced = submitted.getPlacementsList().stream().filter(placement -> !rules.accepts(placement))
            .map(PlayerPlacement::getMinecraftUuid).toList();
        return !unplaced.isEmpty() && rules.accepts(placed) ? Optional.of(new HostedPlayersReport(placed, unplaced)) : Optional.empty();
    }

    private void acceptVoiceRoster(NetworkSession core, VoiceMuteRosterEvent page) {
        if (!withinRate(core, core.rates().voiceRosterPages(), NetworkReport.VOICE_MUTE_ROSTER) || !rules.accepts(page)) {
            return;
        }
        registry.whileRegistered(core.connectionId(), () -> {
            voiceRoster.acceptRoster(core, page);
            return true;
        });
        voiceRoster.publishIfChanged();
    }

    private void acceptStatWipes(NetworkSession core, StatWipePushEvent event) {
        if (event.getStatWipesCount() == 0) {
            return;
        }
        if (!rules.accepts(event)) {
            log.warn("Ignored {} stat wipes from {}: the message is not valid", event.getStatWipesCount(), core.name());
            return;
        }
        if (!core.rates().statWipePushes().tryAcquire()) {
            log.warn("Ignored {} stat wipes from {}: it sends too many at once", event.getStatWipesCount(), core.name());
            return;
        }
        byte[] payload = outbound.prepare(RealtimeEnvelope.newBuilder().setStatWipePush(event).build());
        List<NetworkSession> members = registry.members();
        List<String> memberNames = members.stream().map(NetworkSession::name).toList();
        event.getStatWipesList().forEach(wipe -> statWipeDeliveries.delivered(wipe.getPunishmentId(), memberNames));
        members.forEach(member -> outbound.send(member, payload));
    }

    private void acceptProxyServers(NetworkSession core, ProxyServersEvent event) {
        if (!rules.accepts(event) || !core.rates().proxyServers().tryAcquire()) {
            return;
        }
        core.reportProxyServers(event.getServersList().stream()
            .map(server -> new ProxyServer(server.getName(), server.getAddress()))
            .toList());
    }

    private Disposition acceptFeatureStatus(NetworkSession from, ServerFeatureStatus reported) {
        if (rules.accepts(reported)) {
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

    private void publishUpdateTarget(Supplier<List<NetworkSession>> sessions) {
        synchronized (updateTargetLock) {
            byte[] payload = outbound.prepare(RealtimeEnvelope.newBuilder()
                .setServerUpdateTarget(ServerUpdateProtos.target(pluginTargets.current())).build());
            sessions.get().stream()
                .filter(session -> session.subscribedTo(Topic.TOPIC_MINECRAFT_SERVER_UPDATE))
                .forEach(session -> outbound.sendLatest(session, UPDATE_TARGET_SLOT, payload));
        }
    }

    private Disposition acceptUpdateReport(NetworkSession from, ServerUpdateReport reported) {
        if (rules.accepts(reported)) {
            ServerUpdateProtos.reported(reported).ifPresent(from::reportUpdate);
        }
        return Disposition.HANDLED;
    }

    private void forgetSession(NetworkSession session) {
        watchLists.closed(session.connectionId());
        if (session.isCore()) {
            moderation.coreClosed(session.connectionId());
            hostedPlayers.forget(session.connectionId());
            voiceRoster.coreClosed(session.connectionId());
            captures.coreClosed(session.connectionId());
            voiceQueries.coreClosed(session.connectionId());
            memberActions.coreClosed(session.connectionId());
            return;
        }
        memberActions.memberClosed(session.connectionId());
        voiceRoster.memberClosed(session.connectionId());
        voiceQueries.memberClosed(session.connectionId());
        captures.memberClosed(session.connectionId());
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
}
