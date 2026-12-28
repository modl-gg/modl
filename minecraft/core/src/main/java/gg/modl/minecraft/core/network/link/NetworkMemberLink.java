package gg.modl.minecraft.core.network.link;

import gg.modl.minecraft.core.selfupdate.SelfUpdateChannel;
import gg.modl.minecraft.core.util.Uuids;
import gg.modl.minecraft.api.http.response.StartupResponse;
import gg.modl.minecraft.api.http.response.SyncResponse;
import gg.modl.minecraft.core.connection.PanelLocations;
import gg.modl.minecraft.core.member.MemberSession;
import gg.modl.minecraft.core.feature.FeatureSettingsChannel;
import gg.modl.minecraft.core.impl.http.proto.StatWipeProtoMapper;
import gg.modl.minecraft.core.network.MemberAction;
import gg.modl.minecraft.core.network.MemberActionKind;
import gg.modl.minecraft.core.network.MemberActionOutcome;
import gg.modl.minecraft.core.network.MemberActionSender;
import gg.modl.minecraft.core.network.MemberStatWipes;
import gg.modl.minecraft.core.network.ModerationSnapshotListener;
import gg.modl.minecraft.core.network.ReplayCaptureHandler;
import gg.modl.minecraft.core.network.VoiceCaptureHandler;
import gg.modl.minecraft.core.voice.capture.VoiceBufferState;
import gg.modl.proto.modl.v1.VoiceBufferAnswer;
import gg.modl.proto.modl.v1.VoiceBufferQuery;
import gg.modl.proto.modl.v1.VoiceOfferAnswer;
import gg.modl.proto.modl.v1.VoiceOfferQuery;
import gg.modl.minecraft.core.realtime.ConnectionListener;
import gg.modl.minecraft.core.realtime.RealtimeConnection;
import gg.modl.minecraft.core.realtime.RealtimeTopics;
import gg.modl.minecraft.core.realtime.TerminationReason;
import gg.modl.minecraft.core.service.ReplayCaptureResult;
import gg.modl.minecraft.core.service.ReplayCaptureStatus;
import gg.modl.minecraft.core.service.ReplayRecordingOutcome;
import gg.modl.minecraft.core.service.ReplayRecordingResult;
import gg.modl.minecraft.core.util.Futures;
import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.minecraft.core.util.Scheduling;
import gg.modl.minecraft.core.voice.MemberVoiceSink;
import gg.modl.proto.modl.v1.MemberActionResult;
import gg.modl.proto.modl.v1.ModerationStateEvent;
import gg.modl.proto.modl.v1.NetworkResendRequest;
import gg.modl.proto.modl.v1.RealtimeEnvelope;
import gg.modl.proto.modl.v1.RealtimeEnvelope.PayloadCase;
import gg.modl.proto.modl.v1.ReplayCaptureOutcome;
import gg.modl.proto.modl.v1.ReplayCaptureRequest;
import gg.modl.proto.modl.v1.ServerRole;
import gg.modl.proto.modl.v1.StatWipePushEvent;
import gg.modl.proto.modl.v1.SyncPendingStatWipe;
import gg.modl.proto.modl.v1.Topic;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

public final class NetworkMemberLink implements MemberActionSender {
    static final long ACTION_TIMEOUT_MILLIS = 10_000;
    private static final String THREAD_NAME = "modl-network";

    private final HubModerationSources moderation;
    private final ReplayCaptureHandler captures;
    private final @Nullable VoiceCaptureHandler voiceCaptures;
    private final MemberStatWipes statWipes;
    private final FeatureSettingsChannel featureSettings;
    private final @Nullable MemberVoiceSink voice;
    private final IntSupplier onlinePlayerCount;
    private final Supplier<String> serverName;
    private final Runnable credentialsRejected;
    private final Runnable startupOutdated;
    private final String configPath;
    private final PluginLogger logger;
    private final boolean debugMode;
    private final ScheduledExecutorService scheduler;
    private final PendingRequests<MemberActionOutcome> actions;
    private volatile @Nullable Connection current;
    private boolean closed;

    @Builder
    private NetworkMemberLink(ModerationSnapshotListener moderation, ReplayCaptureHandler captures,
                              @Nullable VoiceCaptureHandler voiceCaptures, MemberStatWipes statWipes,
                              FeatureSettingsChannel featureSettings, @Nullable MemberVoiceSink voice,
                              IntSupplier onlinePlayerCount, Supplier<String> serverName,
                              Runnable credentialsRejected, Runnable startupOutdated, String configPath,
                              PluginLogger logger, boolean debugMode) {
        this.captures = captures;
        this.voiceCaptures = voiceCaptures;
        this.statWipes = statWipes;
        this.featureSettings = featureSettings;
        this.voice = voice;
        this.onlinePlayerCount = onlinePlayerCount;
        this.serverName = serverName;
        this.credentialsRejected = credentialsRejected;
        this.startupOutdated = startupOutdated;
        this.configPath = configPath;
        this.logger = logger;
        this.debugMode = debugMode;
        this.scheduler = Executors.newSingleThreadScheduledExecutor(task -> {
            Thread thread = new Thread(task, THREAD_NAME);
            thread.setDaemon(true);
            return thread;
        });
        this.moderation = new HubModerationSources(moderation, scheduler);
        this.actions = new PendingRequests<>(scheduler);
    }

    static String rejectedKeyNotice(String configPath) {
        return "[network] The modl server rejected the server key; retrying. Check remote.api-key in " + configPath + ".";
    }

    static String endedNotice(TerminationReason reason) {
        return "[network] Staff tools on this server stay off: the modl server ended live updates (" + reason.description()
                + "). Restart this server once it is fixed.";
    }

    static String proxyCommandsDisabledNotice() {
        return "[network] /proxycmd is disabled for this server's key; enable it in " + PanelLocations.MINECRAFT_SERVERS + ".";
    }

    public synchronized void connect(MemberSession session) {
        disconnect();
        if (closed) return;
        StartupResponse startup = session.getStartup();
        Set<Topic> topics = RealtimeTopics.union(RealtimeTopics.memberNetworkTopicsGrantedBy(startup),
                RealtimeTopics.union(RealtimeTopics.featureTopicsGrantedBy(startup),
                        RealtimeTopics.serverUpdateTopicsGrantedBy(startup)));
        if (topics.isEmpty()) {
            moderation.ended();
            return;
        }
        RealtimeConnection connection = new RealtimeConnection(session.getConnections(), protocolVersion(startup), topics,
                serverName, startup.getServerInstanceId(), ServerRole.SERVER_ROLE_MEMBER, logger, debugMode);
        Connection created = new Connection(connection, session.getConnections().baseUrl(), startup.getServerKeyName());
        connection.register(PayloadCase.MODERATION_STATE, envelope -> onModeration(envelope.getModerationState()));
        connection.register(PayloadCase.MEMBER_ACTION_RESULT, envelope -> onResult(envelope.getMemberActionResult()));
        connection.register(PayloadCase.REPLAY_CAPTURE_REQUEST, envelope -> onReplayRequest(envelope.getReplayCaptureRequest(), connection::send));
        connection.register(PayloadCase.STAT_WIPE_PUSH, envelope -> onStatWipes(envelope.getStatWipePush()));
        MemberVoiceSink voiceSink = voice;
        if (voiceSink != null) {
            connection.register(PayloadCase.VOICE_MUTE_ROSTER, envelope -> voiceSink.roster(envelope.getVoiceMuteRoster()));
        }
        VoiceCaptureHandler voiceHandler = voiceCaptures;
        if (voiceHandler != null) {
            connection.register(PayloadCase.VOICE_CAPTURE_REQUEST,
                    envelope -> VoiceCaptureReplies.answer(voiceHandler, envelope.getVoiceCaptureRequest(), connection, logger));
            connection.register(PayloadCase.VOICE_OFFER_QUERY,
                    envelope -> onVoiceOffer(voiceHandler, envelope.getVoiceOfferQuery(), connection));
            connection.register(PayloadCase.VOICE_BUFFER_QUERY,
                    envelope -> onVoiceBufferQuery(voiceHandler, envelope.getVoiceBufferQuery(), connection));
            connection.register(PayloadCase.VOICE_BUFFER_RANK,
                    envelope -> voiceHandler.raiseBuffering(envelope.getVoiceBufferRank()));
        }
        connection.register(PayloadCase.SYNC_REQUESTED, envelope -> startupOutdated.run());
        connection.register(PayloadCase.NETWORK_RESEND, envelope -> created.onResend(envelope.getNetworkResend()));
        featureSettings.attachTo(connection);
        created.stopReportingUpdates = SelfUpdateChannel.attach(session.getConnections().updates(), connection);
        connection.addListener(created);
        current = created;
        created.start();
    }

    public synchronized void disconnect() {
        Connection ended = current;
        current = null;
        if (ended == null) return;
        ended.stop();
        actions.failAll(MemberActionOutcome.NO_CORE);
        moderation.disconnected();
    }

    public synchronized void shutdown() {
        closed = true;
        disconnect();
        scheduler.shutdownNow();
    }

    public boolean isConnected() {
        Connection connection = current;
        return connection != null && connection.realtime.isConnected();
    }

    @Override
    public void send(MemberAction action, Consumer<MemberActionOutcome> onResult) {
        Connection connection = current;
        if (connection == null || !connection.realtime.isConnected()) {
            onResult.accept(MemberActionOutcome.NO_CORE);
            return;
        }
        RealtimeEnvelope request = RealtimeEnvelope.newBuilder().setMemberAction(MemberActionProtos.toProto(action)).build();
        Futures.whenSucceeded(actions.submit(action.getRequestId(), ACTION_TIMEOUT_MILLIS, MemberActionOutcome.NO_CORE,
                MemberActionOutcome.NO_CORE, () -> connection.realtime.send(request)), outcome -> {
                    if (outcome == MemberActionOutcome.NOT_PERMITTED && action.getKind() == MemberActionKind.PROXY_COMMAND) {
                        logger.warning(proxyCommandsDisabledNotice());
                    }
                    onResult.accept(outcome);
                }, logger);
    }

    void onModeration(ModerationStateEvent event) {
        moderation.accept(event);
    }

    void onResult(MemberActionResult result) {
        actions.answer(result.getRequestId(), MemberActionProtos.outcomeOf(result.getStatus()));
    }

    void onStatWipes(StatWipePushEvent push) {
        for (SyncPendingStatWipe pushed : push.getStatWipesList()) {
            SyncResponse.PendingStatWipe wipe = StatWipeProtoMapper.fromNetwork(pushed);
            UUID uuid = Uuids.parse(wipe.getMinecraftUuid());
            if (uuid == null) {
                logger.warning("[stat-wipe] Ignored a stat wipe for an invalid player id from the modl network");
                continue;
            }
            statWipes.execute(wipe.getUsername(), uuid, wipe.getPunishmentId());
        }
    }

    static ReplayCaptureOutcome outcomeOf(ReplayCaptureStatus status) {
        if (status == null) return ReplayCaptureOutcome.REPLAY_CAPTURE_OUTCOME_ERROR;
        switch (status) {
            case OK:
                return ReplayCaptureOutcome.REPLAY_CAPTURE_OUTCOME_OK;
            case NO_ACTIVE_RECORDING:
                return ReplayCaptureOutcome.REPLAY_CAPTURE_OUTCOME_NO_ACTIVE_RECORDING;
            case NOT_LOCAL:
                return ReplayCaptureOutcome.REPLAY_CAPTURE_OUTCOME_NOT_HOSTED;
            default:
                return ReplayCaptureOutcome.REPLAY_CAPTURE_OUTCOME_ERROR;
        }
    }

    void onVoiceOffer(VoiceCaptureHandler handler, VoiceOfferQuery query, RealtimeConnection connection) {
        boolean heard;
        try {
            heard = handler.offers(query);
        } catch (RuntimeException failure) {
            logger.debug("[voice] Could not answer a voice offer query: " + failure);
            heard = false;
        }
        if (connection.accepts(Topic.TOPIC_NETWORK_VOICE)) connection.send(offerAnswer(query, heard));
    }

    static RealtimeEnvelope offerAnswer(VoiceOfferQuery query, boolean heard) {
        return RealtimeEnvelope.newBuilder()
                .setVoiceOfferAnswer(VoiceOfferAnswer.newBuilder().setRequestId(query.getRequestId()).setHeard(heard))
                .build();
    }

    void onVoiceBufferQuery(VoiceCaptureHandler handler, VoiceBufferQuery query, RealtimeConnection connection) {
        VoiceBufferState state;
        try {
            state = handler.bufferState(query);
        } catch (RuntimeException failure) {
            logger.debug("[voice] Could not answer a voice buffer query: " + failure);
            state = VoiceBufferState.UNKNOWN;
        }
        if (connection.accepts(Topic.TOPIC_NETWORK_VOICE)) connection.send(bufferAnswer(query, state));
    }

    static RealtimeEnvelope bufferAnswer(VoiceBufferQuery query, VoiceBufferState state) {
        return RealtimeEnvelope.newBuilder()
                .setVoiceBufferAnswer(VoiceBufferAnswer.newBuilder().setRequestId(query.getRequestId()).setStatus(state.toProto()))
                .build();
    }

    void onReplayRequest(ReplayCaptureRequest request, Consumer<RealtimeEnvelope> reply) {
        UUID target = Uuids.parse(request.getTargetUuid());
        String requestId = request.getRequestId();
        if (target == null) {
            answerCapture(reply, requestId, ReplayCaptureResult.error());
            return;
        }
        String name = request.getTargetName();
        switch (request.getAction()) {
            case REPLAY_REQUEST_ACTION_CAPTURE:
                Futures.whenComplete(captures.capture(target, name), (result, failure) -> answerCapture(reply, requestId,
                        failure != null || result == null ? ReplayCaptureResult.error() : result), logger);
                return;
            case REPLAY_REQUEST_ACTION_START_RECORDING:
                answerRecording(reply, requestId, captures.startRecording(target, name));
                return;
            case REPLAY_REQUEST_ACTION_STOP_RECORDING:
                answerRecording(reply, requestId, captures.stopRecording(target, name));
                return;
            case REPLAY_REQUEST_ACTION_RECORDING_STATUS:
                answerRecording(reply, requestId, captures.recordingStatus(target, name));
                return;
            default:
                answerCapture(reply, requestId, ReplayCaptureResult.error());
        }
    }

    private static void answerCapture(Consumer<RealtimeEnvelope> reply, String requestId, ReplayCaptureResult result) {
        gg.modl.proto.modl.v1.ReplayCaptureResult.Builder answer = gg.modl.proto.modl.v1.ReplayCaptureResult.newBuilder()
                .setRequestId(requestId)
                .setOutcome(outcomeOf(result.getStatus()));
        String replayId = result.getReplayId();
        if (replayId != null) answer.setReplayId(replayId);
        reply.accept(RealtimeEnvelope.newBuilder().setReplayCaptureResult(answer).build());
    }

    private void answerRecording(Consumer<RealtimeEnvelope> reply, String requestId,
                                 CompletableFuture<ReplayRecordingResult> pending) {
        Futures.whenComplete(pending, (result, failure) -> {
            ReplayRecordingResult answer = failure != null || result == null
                    ? ReplayRecordingResult.of(ReplayRecordingOutcome.ERROR) : result;
            reply.accept(RealtimeEnvelope.newBuilder()
                    .setReplayCaptureResult(ReplayRecordingProtos.toResult(requestId, answer)).build());
        }, logger);
    }

    private static int protocolVersion(StartupResponse startup) {
        Integer advertised = startup.getRealtimeProtocolVersion();
        return advertised != null ? advertised : 1;
    }

    private final class Connection implements ConnectionListener {
        private final RealtimeConnection realtime;
        private final MemberLinkNotices notices;
        private final HostedPlayerCountReporter hosted;
        private Runnable stopHostedFlush = () -> { };
        private Runnable stopReportingUpdates = () -> { };
        private volatile boolean stopped;

        private Connection(RealtimeConnection realtime, String url, @Nullable String keyName) {
            this.realtime = realtime;
            this.notices = new MemberLinkNotices(scheduler, logger, url, keyName, serverName.get());
            this.hosted = new HostedPlayerCountReporter(onlinePlayerCount, realtime::send);
        }

        private void start() {
            notices.start();
            stopHostedFlush = repeatHostedFlush();
            realtime.start();
        }

        private void stop() {
            stopped = true;
            stopReporting();
            stopReportingUpdates.run();
            realtime.stop();
        }

        private void stopReporting() {
            notices.stop();
            stopHostedFlush.run();
        }

        private void onResend(NetworkResendRequest request) {
            if (request.getHostedPlayers()) submit(hosted::resend);
            submit(featureSettings::resendStatus);
        }

        @Override
        public void onConnected(boolean first) {
            if (stopped) return;
            notices.connected();
            moderation.connected();
            submit(hosted::connected);
            if (!first) startupOutdated.run();
        }

        @Override
        public void onDisconnected() {
            if (stopped) return;
            moderation.disconnected();
            submit(hosted::disconnected);
            actions.failAll(MemberActionOutcome.NO_CORE);
            notices.disconnected();
        }

        @Override
        public void onReplaced() {
            if (stopped) return;
            notices.replaced();
        }

        @Override
        public void onTerminated(TerminationReason reason) {
            if (stopped) return;
            if (reason != TerminationReason.CREDENTIALS_REJECTED) {
                stopReporting();
                moderation.ended();
                logger.warning(endedNotice(reason));
                return;
            }
            logger.warning(rejectedKeyNotice(configPath));
            credentialsRejected.run();
        }

        private Runnable repeatHostedFlush() {
            try {
                return Scheduling.withFixedDelay(scheduler, hosted::flush, HostedPlayersReporter.FLUSH_INTERVAL_MILLIS,
                        HostedPlayersReporter.FLUSH_INTERVAL_MILLIS, TimeUnit.MILLISECONDS, logger);
            } catch (RejectedExecutionException stopping) {
                return () -> { };
            }
        }

        private void submit(Runnable task) {
            try {
                scheduler.execute(task);
            } catch (RejectedExecutionException stopping) {
                logger.debug("[network] Dropped a link task because the scheduler is stopping");
            }
        }
    }
}
