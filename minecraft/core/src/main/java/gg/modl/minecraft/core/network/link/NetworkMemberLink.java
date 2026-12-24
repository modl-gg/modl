package gg.modl.minecraft.core.network.link;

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
import gg.modl.proto.modl.v1.VoiceCaptureOutcome;
import gg.modl.proto.modl.v1.VoiceCaptureRequest;
import gg.modl.proto.modl.v1.VoiceCaptureResult;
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
import gg.modl.minecraft.core.voice.MemberVoiceSink;
import gg.modl.proto.modl.v1.MemberActionResult;
import gg.modl.proto.modl.v1.ModerationStateEvent;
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

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

public final class NetworkMemberLink implements MemberActionSender {
    static final long ACTION_TIMEOUT_MILLIS = 10_000;
    static final int MAX_PENDING_ACTIONS = 256;
    private static final String THREAD_NAME = "modl-network";
    private static final String HUB_SOURCE_PREFIX = "hub:";

    private final ModerationSnapshotListener moderation;
    private final ReplayCaptureHandler captures;
    private final @Nullable VoiceCaptureHandler voiceCaptures;
    private final MemberStatWipes statWipes;
    private final FeatureSettingsChannel featureSettings;
    private final @Nullable MemberVoiceSink voice;
    private final IntSupplier onlinePlayerCount;
    private final Supplier<String> serverName;
    private final Runnable credentialsRejected;
    private final String configPath;
    private final PluginLogger logger;
    private final boolean debugMode;
    private final ScheduledExecutorService scheduler;
    private final Map<String, PendingAction> pending = new ConcurrentHashMap<>();
    private volatile @Nullable Connection current;

    @Builder
    private NetworkMemberLink(ModerationSnapshotListener moderation, ReplayCaptureHandler captures,
                              @Nullable VoiceCaptureHandler voiceCaptures, MemberStatWipes statWipes,
                              FeatureSettingsChannel featureSettings, @Nullable MemberVoiceSink voice,
                              IntSupplier onlinePlayerCount, Supplier<String> serverName,
                              Runnable credentialsRejected, String configPath, PluginLogger logger, boolean debugMode) {
        this.moderation = moderation;
        this.captures = captures;
        this.voiceCaptures = voiceCaptures;
        this.statWipes = statWipes;
        this.featureSettings = featureSettings;
        this.voice = voice;
        this.onlinePlayerCount = onlinePlayerCount;
        this.serverName = serverName;
        this.credentialsRejected = credentialsRejected;
        this.configPath = configPath;
        this.logger = logger;
        this.debugMode = debugMode;
        this.scheduler = Executors.newSingleThreadScheduledExecutor(task -> {
            Thread thread = new Thread(task, THREAD_NAME);
            thread.setDaemon(true);
            return thread;
        });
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
        StartupResponse startup = session.getStartup();
        Set<Topic> topics = RealtimeTopics.union(RealtimeTopics.memberNetworkTopicsGrantedBy(startup),
                RealtimeTopics.featureTopicsGrantedBy(startup));
        if (topics.isEmpty()) return;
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
                    envelope -> onVoiceRequest(voiceHandler, envelope.getVoiceCaptureRequest(), connection));
            connection.register(PayloadCase.VOICE_OFFER_QUERY,
                    envelope -> onVoiceOffer(voiceHandler, envelope.getVoiceOfferQuery(), connection));
            connection.register(PayloadCase.VOICE_BUFFER_QUERY,
                    envelope -> onVoiceBufferQuery(voiceHandler, envelope.getVoiceBufferQuery(), connection));
            connection.register(PayloadCase.VOICE_BUFFER_RANK,
                    envelope -> voiceHandler.raiseBuffering(envelope.getVoiceBufferRank()));
        }
        featureSettings.attachTo(connection);
        connection.addListener(created);
        current = created;
        created.start();
    }

    public synchronized void disconnect() {
        Connection ended = current;
        current = null;
        if (ended == null) return;
        ended.stop();
        failPending(MemberActionOutcome.NO_CORE);
        moderation.linkDown();
    }

    public void shutdown() {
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
        if (connection == null || !connection.realtime.isConnected() || pending.size() >= MAX_PENDING_ACTIONS) {
            onResult.accept(MemberActionOutcome.NO_CORE);
            return;
        }
        PendingAction waiting = new PendingAction(action, onResult);
        pending.put(action.getRequestId(), waiting);
        waiting.timeout = schedule(() -> complete(action.getRequestId(), MemberActionOutcome.NO_CORE), ACTION_TIMEOUT_MILLIS);
        if (!connection.realtime.send(RealtimeEnvelope.newBuilder()
                .setMemberAction(MemberActionProtos.toProto(action))
                .build())) {
            complete(action.getRequestId(), MemberActionOutcome.NO_CORE);
        }
    }

    void onModeration(ModerationStateEvent event) {
        String source = HUB_SOURCE_PREFIX + event.getSourceInstanceId();
        if (event.getRetired()) moderation.retire(source);
        else moderation.accept(source, ModerationStateProtos.fromProto(event));
    }

    void onResult(MemberActionResult result) {
        MemberActionOutcome outcome = MemberActionProtos.outcomeOf(result.getStatus());
        PendingAction waiting = pending.get(result.getRequestId());
        if (outcome == MemberActionOutcome.NOT_PERMITTED && waiting != null
                && waiting.action.getKind() == MemberActionKind.PROXY_COMMAND) {
            logger.warning(proxyCommandsDisabledNotice());
        }
        complete(result.getRequestId(), outcome);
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

    void onVoiceRequest(VoiceCaptureHandler handler, VoiceCaptureRequest request, RealtimeConnection connection) {
        Futures.whenComplete(handler.capture(request), (result, failure) -> {
            if (!connection.accepts(Topic.TOPIC_NETWORK_VOICE)) return;
            VoiceCaptureResult answer = failure != null || result == null
                    ? VoiceCaptureResult.newBuilder().setRequestId(request.getRequestId())
                            .setOutcome(VoiceCaptureOutcome.VOICE_CAPTURE_OUTCOME_FAILED).build()
                    : result;
            connection.send(RealtimeEnvelope.newBuilder().setVoiceCaptureResult(answer).build());
        }, logger);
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
            state = VoiceBufferState.NOT_BUFFERED;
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

    private void complete(String requestId, MemberActionOutcome outcome) {
        PendingAction waiting = pending.remove(requestId);
        if (waiting == null) return;
        ScheduledFuture<?> timeout = waiting.timeout;
        if (timeout != null) timeout.cancel(false);
        waiting.onResult.accept(outcome);
    }

    private void failPending(MemberActionOutcome outcome) {
        List<String> requestIds = new ArrayList<>(pending.keySet());
        for (String requestId : requestIds) complete(requestId, outcome);
    }

    private @Nullable ScheduledFuture<?> schedule(Runnable task, long delayMillis) {
        try {
            return scheduler.schedule(task, delayMillis, TimeUnit.MILLISECONDS);
        } catch (RejectedExecutionException stopped) {
            return null;
        }
    }

    private static int protocolVersion(StartupResponse startup) {
        Integer advertised = startup.getRealtimeProtocolVersion();
        return advertised != null ? advertised : 1;
    }

    private final class Connection implements ConnectionListener {
        private final RealtimeConnection realtime;
        private final MemberLinkNotices notices;
        private final HostedPlayerCountReporter hosted;
        private @Nullable ScheduledFuture<?> hostedFlush;
        private volatile boolean stopped;

        private Connection(RealtimeConnection realtime, String url, @Nullable String keyName) {
            this.realtime = realtime;
            this.notices = new MemberLinkNotices(scheduler, logger, url, keyName, serverName.get());
            this.hosted = new HostedPlayerCountReporter(onlinePlayerCount, realtime::send);
        }

        private void start() {
            notices.start();
            hostedFlush = scheduleRepeating(hosted::flush);
            realtime.start();
        }

        private void stop() {
            stopped = true;
            notices.stop();
            cancel(hostedFlush);
            realtime.stop();
        }

        @Override
        public void onConnected(boolean first) {
            if (stopped) return;
            notices.connected();
            moderation.linkUp();
            submit(hosted::connected);
        }

        @Override
        public void onDisconnected() {
            if (stopped) return;
            moderation.linkDown();
            submit(hosted::disconnected);
            failPending(MemberActionOutcome.NO_CORE);
            notices.disconnected();
        }

        @Override
        public void onResyncAdvised() {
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
                logger.warning(endedNotice(reason));
                return;
            }
            logger.warning(rejectedKeyNotice(configPath));
            credentialsRejected.run();
        }

        private @Nullable ScheduledFuture<?> scheduleRepeating(Runnable task) {
            try {
                return scheduler.scheduleWithFixedDelay(task, HostedPlayersReporter.FLUSH_INTERVAL_MILLIS,
                        HostedPlayersReporter.FLUSH_INTERVAL_MILLIS, TimeUnit.MILLISECONDS);
            } catch (RejectedExecutionException stopping) {
                return null;
            }
        }

        private void submit(Runnable task) {
            try {
                scheduler.execute(task);
            } catch (RejectedExecutionException stopping) {
                logger.debug("[network] Dropped a link task because the scheduler is stopping");
            }
        }

        private void cancel(@Nullable ScheduledFuture<?> task) {
            if (task != null) task.cancel(false);
        }
    }

    private static final class PendingAction {
        private final MemberAction action;
        private final Consumer<MemberActionOutcome> onResult;
        private volatile @Nullable ScheduledFuture<?> timeout;

        private PendingAction(MemberAction action, Consumer<MemberActionOutcome> onResult) {
            this.action = action;
            this.onResult = onResult;
        }
    }
}
