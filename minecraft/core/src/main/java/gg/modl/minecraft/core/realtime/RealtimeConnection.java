package gg.modl.minecraft.core.realtime;

import gg.modl.minecraft.core.boot.VersionMismatchFailure;
import gg.modl.minecraft.core.connection.BackendConnections;
import gg.modl.minecraft.core.connection.BackendEndpoint;
import gg.modl.minecraft.core.plugin.PluginInfo;
import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.minecraft.core.util.Scheduling;
import gg.modl.proto.modl.v1.ClientHello;
import gg.modl.proto.modl.v1.ClientKind;
import gg.modl.proto.modl.v1.Heartbeat;
import gg.modl.proto.modl.v1.RealtimeCloseCode;
import gg.modl.proto.modl.v1.RealtimeEnvelope;
import gg.modl.proto.modl.v1.RealtimeEnvelope.PayloadCase;
import gg.modl.proto.modl.v1.ReconnectAction;
import gg.modl.proto.modl.v1.ReconnectAdvice;
import gg.modl.proto.modl.v1.ServerRole;
import gg.modl.proto.modl.v1.Subscribe;
import gg.modl.proto.modl.v1.Topic;
import gg.modl.update.version.ReleaseVersion;
import org.java_websocket.client.WebSocketClient;
import org.java_websocket.drafts.Draft_6455;
import org.java_websocket.exceptions.WebsocketNotConnectedException;
import org.java_websocket.framing.CloseFrame;
import org.java_websocket.handshake.ServerHandshake;
import org.jspecify.annotations.Nullable;

import java.nio.ByteBuffer;
import java.util.Collections;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;
import java.util.function.Supplier;

public final class RealtimeConnection {
    private static final String HOST_HEADER = "Host";
    private static final long HEARTBEAT_INTERVAL_SECONDS = 25;
    static final long INBOUND_LIVENESS_TIMEOUT_MILLIS = HEARTBEAT_INTERVAL_SECONDS * 3 * 1000;
    static final int CONNECT_TIMEOUT_MILLIS = 10_000;
    private static final long MAX_RECONNECT_DELAY_MS = 30000;
    private static final long MAX_ADVISED_RECONNECT_DELAY_MS = 60000;
    static final long RATE_LIMITED_RECONNECT_DELAY_MS = 30000;
    static final long VERSION_MISMATCH_RECONNECT_DELAY_MS = 60000;
    public static final long SESSION_REPLACED_RECONNECT_DELAY_MS = 60000;
    private static final Set<PayloadCase> TRANSPORT_PAYLOADS = Collections.unmodifiableSet(EnumSet.of(
        PayloadCase.SERVER_HELLO, PayloadCase.HEARTBEAT, PayloadCase.RECONNECT_ADVICE, PayloadCase.ERROR));

    private enum State { DISCONNECTED, CONNECTING, CONNECTED, TERMINAL }

    private final BackendConnections connections;
    private final int protocolVersion;
    private final Set<Topic> topics;
    private final Supplier<String> serverName;
    private final @Nullable String serverInstanceId;
    private final ServerRole role;
    private final PluginLogger logger;
    private final boolean debugMode;
    private final RealtimeTimings timings;
    private final ScheduledExecutorService executor;
    private final AtomicLong heartbeatSequence = new AtomicLong(0);
    private final Random random = new Random();
    private final ConcurrentMap<PayloadCase, RealtimeInbound> inbound = new ConcurrentHashMap<>();
    private final List<ConnectionListener> listeners = new CopyOnWriteArrayList<>();

    private final Object stateLock = new Object();
    private volatile State state = State.DISCONNECTED;
    private boolean started;
    private @Nullable WebSocketClient client;
    private @Nullable Runnable heartbeatCancel;
    private @Nullable Runnable handshakeDeadlineCancel;
    private boolean connectedOnce;
    private int reconnectAttempt;
    private @Nullable Runnable reconnectCancel;
    private boolean resumableWithNewKey;
    private @Nullable Long reconnectDelayOverrideMs;
    private volatile long lastInboundFrameMillis;
    private volatile String advertisedServerVersion = "";
    private volatile Set<Topic> acceptedTopics = Collections.emptySet();

    public RealtimeConnection(BackendConnections connections, int protocolVersion, Set<Topic> topics,
                              Supplier<String> serverName, @Nullable String serverInstanceId,
                              PluginLogger logger, boolean debugMode) {
        this(connections, protocolVersion, topics, serverName, serverInstanceId, ServerRole.SERVER_ROLE_CORE, logger, debugMode);
    }

    public RealtimeConnection(BackendConnections connections, int protocolVersion, Set<Topic> topics,
                              Supplier<String> serverName, @Nullable String serverInstanceId, ServerRole role,
                              PluginLogger logger, boolean debugMode) {
        this(connections, protocolVersion, topics, serverName, serverInstanceId, role, logger, debugMode,
            RealtimeTimings.STANDARD);
    }

    RealtimeConnection(BackendConnections connections, int protocolVersion, Set<Topic> topics,
                       Supplier<String> serverName, @Nullable String serverInstanceId, ServerRole role,
                       PluginLogger logger, boolean debugMode, RealtimeTimings timings) {
        this.connections = connections;
        this.role = role;
        this.timings = timings;
        this.protocolVersion = protocolVersion;
        this.topics = Collections.unmodifiableSet(new LinkedHashSet<>(topics));
        this.serverName = serverName;
        this.serverInstanceId = serverInstanceId;
        this.logger = logger;
        this.debugMode = debugMode;
        this.executor = newExecutor();
    }

    private static ScheduledExecutorService newExecutor() {
        ScheduledThreadPoolExecutor executor = new ScheduledThreadPoolExecutor(1, work -> {
            Thread thread = new Thread(work, "modl-realtime");
            thread.setDaemon(true);
            return thread;
        });
        executor.setExecuteExistingDelayedTasksAfterShutdownPolicy(false);
        executor.setRemoveOnCancelPolicy(true);
        return executor;
    }

    public void register(PayloadCase payloadCase, RealtimeInbound handler) {
        if (TRANSPORT_PAYLOADS.contains(payloadCase)) {
            throw new IllegalArgumentException(payloadCase + " is handled by the realtime transport");
        }
        if (inbound.putIfAbsent(payloadCase, handler) != null) {
            throw new IllegalStateException("a realtime handler is already registered for " + payloadCase);
        }
    }

    public void addListener(ConnectionListener listener) {
        listeners.add(listener);
    }

    public void start() {
        synchronized (stateLock) {
            if (started || state != State.DISCONNECTED) return;
            started = true;
            state = State.CONNECTING;
        }
        executor.execute(this::connectOnce);
    }

    public void stop() {
        WebSocketClient open;
        synchronized (stateLock) {
            state = State.TERMINAL;
            resumableWithNewKey = false;
            open = detachClientLocked();
        }
        safeClose(open);
        notifyListeners(ConnectionListener::onDisconnected);
        executor.shutdown();
    }

    public boolean isConnected() {
        return state == State.CONNECTED;
    }

    public boolean accepts(Topic topic) {
        return isConnected() && acceptedTopics.contains(topic);
    }

    public boolean send(RealtimeEnvelope envelope) {
        WebSocketClient target;
        synchronized (stateLock) {
            target = client;
            if (state != State.CONNECTED || target == null) return false;
        }
        return send(target, envelope);
    }

    private boolean isTerminated() {
        return state == State.TERMINAL;
    }

    private boolean isCurrent(WebSocketClient source) {
        synchronized (stateLock) {
            return source == client;
        }
    }

    private void connectOnce() {
        WebSocketClient nextClient;
        synchronized (stateLock) {
            if (state == State.TERMINAL) return;
            state = State.CONNECTING;
            reconnectCancel = null;
        }

        try {
            BackendEndpoint endpoint = connections.endpoint();
            Map<String, String> headers = connections.requestHeaders();
            headers.put(HOST_HEADER, endpoint.getAddress().authority());

            nextClient = new WebSocketClient(endpoint.resolvedRealtimeUri(), new Draft_6455(), headers,
                CONNECT_TIMEOUT_MILLIS) {
                @Override
                public void onOpen(ServerHandshake handshake) {
                    handleOpen(this);
                }

                @Override
                public void onMessage(String message) {
                    if (debugMode) logger.warning("[Realtime] Ignoring text frame from backend");
                }

                @Override
                public void onMessage(ByteBuffer bytes) {
                    markInbound(this);
                    handOver(() -> handleBinaryMessage(this, bytes));
                }

                @Override
                public void onClose(int code, String reason, boolean remote) {
                    handOver(() -> handleClose(this, code, reason));
                }

                @Override
                public void onError(Exception exception) {
                    handOver(() -> handleError(this, exception));
                }
            };

            if (adopt(nextClient)) nextClient.connect();
        } catch (Exception e) {
            logger.warning("[Realtime] Failed to start WebSocket: " + e.getMessage());
            teardown();
            scheduleReconnect();
        }
    }

    private boolean adopt(WebSocketClient pending) {
        synchronized (stateLock) {
            if (state == State.TERMINAL) return false;
            client = pending;
            armHandshakeDeadlineLocked(pending);
            return true;
        }
    }

    private void handOver(Runnable event) {
        try {
            Scheduling.after(executor, event, 0, TimeUnit.MILLISECONDS, logger);
        } catch (RejectedExecutionException stopped) {
            logger.debug("[Realtime] Dropped an event of a stopped connection");
        }
    }

    private void armHandshakeDeadlineLocked(WebSocketClient pending) {
        cancelHandshakeDeadlineLocked();
        handshakeDeadlineCancel = Scheduling.after(executor, () -> onHandshakeDeadline(pending),
            timings.getHandshakeTimeoutMillis(), TimeUnit.MILLISECONDS, logger);
    }

    private void onHandshakeDeadline(WebSocketClient pending) {
        synchronized (stateLock) {
            if (pending != client || state != State.CONNECTING) return;
            detachClientLocked();
            state = State.DISCONNECTED;
        }
        logger.warning("[Realtime] No answer from the backend within "
            + (timings.getHandshakeTimeoutMillis() / 1000) + "s; reconnecting");
        safeClose(pending);
        abort(pending);
        notifyListeners(ConnectionListener::onDisconnected);
        scheduleReconnect();
    }

    private void handleOpen(WebSocketClient openedClient) {
        if (!isCurrent(openedClient)) {
            safeClose(openedClient);
            return;
        }
        if (debugMode) logger.info("[Realtime] WebSocket connected, sending ClientHello");
        send(openedClient, buildClientHello());
        synchronized (stateLock) {
            if (state == State.TERMINAL || openedClient != client) return;
            lastInboundFrameMillis = System.currentTimeMillis();
            cancelHeartbeatLocked();
            heartbeatCancel = Scheduling.withFixedDelay(executor, () -> heartbeatTick(openedClient),
                HEARTBEAT_INTERVAL_SECONDS, HEARTBEAT_INTERVAL_SECONDS, TimeUnit.SECONDS, logger);
        }
    }

    private void markInbound(WebSocketClient source) {
        if (isCurrent(source)) lastInboundFrameMillis = System.currentTimeMillis();
    }

    private void handleBinaryMessage(WebSocketClient source, ByteBuffer bytes) {
        if (!isCurrent(source)) return;
        try {
            RealtimeEnvelope envelope = RealtimeEnvelope.parseFrom(bytes);
            switch (envelope.getPayloadCase()) {
                case SERVER_HELLO:
                    onServerHello(source, envelope);
                    break;
                case HEARTBEAT:
                    if (debugMode) logger.info("[Realtime] Backend heartbeat received");
                    break;
                case RECONNECT_ADVICE:
                    handleReconnectAdvice(envelope.getReconnectAdvice());
                    break;
                case ERROR:
                    onBackendError(envelope.getError());
                    break;
                default:
                    dispatchInbound(envelope);
                    break;
            }
        } catch (Exception e) {
            logger.warning("[Realtime] Failed to process WebSocket frame: " + e.getMessage());
        }
    }

    private void dispatchInbound(RealtimeEnvelope envelope) {
        RealtimeInbound handler = inbound.get(envelope.getPayloadCase());
        if (handler != null) handler.receive(envelope);
        else if (debugMode) logger.info("[Realtime] Ignored advisory payload: " + envelope.getPayloadCase());
    }

    private void onServerHello(WebSocketClient source, RealtimeEnvelope envelope) {
        boolean firstConnect;
        synchronized (stateLock) {
            if (state == State.TERMINAL || source != client) return;
            cancelHandshakeDeadlineLocked();
            acceptedTopics = acceptedBy(envelope);
            state = State.CONNECTED;
            firstConnect = !connectedOnce;
            connectedOnce = true;
        }
        send(source, buildSubscribe());
        notifyListeners(listener -> listener.onConnected(firstConnect));
        if (debugMode) logger.info("[Realtime] ServerHello accepted " + envelope.getServerHello().getAcceptedTopicsCount() + " topics");
    }

    private static Set<Topic> acceptedBy(RealtimeEnvelope hello) {
        Set<Topic> accepted = EnumSet.noneOf(Topic.class);
        for (Topic topic : hello.getServerHello().getAcceptedTopicsList()) {
            if (topic != Topic.UNRECOGNIZED) accepted.add(topic);
        }
        return Collections.unmodifiableSet(accepted);
    }

    private void handleReconnectAdvice(ReconnectAdvice advice) {
        if (advice.getAction() != ReconnectAction.RECONNECT_ACTION_RECONNECT || !advice.hasRetryAfterMs()) return;
        synchronized (stateLock) {
            reconnectDelayOverrideMs = (long) advice.getRetryAfterMs();
        }
    }

    private void handleClose(WebSocketClient source, int code, String reason) {
        Optional<TerminationReason> termination = terminationForClose(code);
        boolean reconnect = !termination.isPresent();
        synchronized (stateLock) {
            if (source != client || state == State.TERMINAL) return;
            detachClientLocked();
            state = reconnect ? State.DISCONNECTED : State.TERMINAL;
            resumableWithNewKey = termination.isPresent() && termination.get() == TerminationReason.CREDENTIALS_REJECTED;
            if (isRateLimitedClose(code)) reconnectDelayOverrideMs = RATE_LIMITED_RECONNECT_DELAY_MS;
            if (isVersionMismatchClose(code)) reconnectDelayOverrideMs = VERSION_MISMATCH_RECONNECT_DELAY_MS;
            if (isSessionReplacedClose(code)) reconnectDelayOverrideMs = SESSION_REPLACED_RECONNECT_DELAY_MS;
        }
        safeClose(source);
        if (isVersionMismatchClose(code)) connections.report(versionMismatch(advertisedServerVersion));
        advertisedServerVersion = "";
        notifyListeners(ConnectionListener::onDisconnected);
        if (isSessionReplacedClose(code)) notifyListeners(ConnectionListener::onReplaced);
        if (debugMode) logger.info("[Realtime] WebSocket closed (" + code + "): " + reason);
        if (reconnect) {
            scheduleReconnect();
            return;
        }
        logger.debug("[Realtime] Backend ended realtime (" + code + "): " + reason);
        notifyListeners(listener -> listener.onTerminated(termination.get()));
        if (termination.get() == TerminationReason.CREDENTIALS_REJECTED) connections.reportKeyRejected();
    }

    public void resumeWithNewKey() {
        synchronized (stateLock) {
            if (!resumableWithNewKey || state != State.TERMINAL) return;
            resumableWithNewKey = false;
            state = State.CONNECTING;
            reconnectAttempt = 0;
        }
        try {
            executor.execute(this::connectOnce);
        } catch (RejectedExecutionException stopped) {
            synchronized (stateLock) {
                state = State.TERMINAL;
            }
        }
    }

    public void reconnectNow() {
        try {
            executor.execute(this::reconnectWithoutWaiting);
        } catch (RejectedExecutionException stopped) {
            logger.debug("[Realtime] A stopped connection does not reconnect");
        }
    }

    private void reconnectWithoutWaiting() {
        boolean attached;
        synchronized (stateLock) {
            if (!started || state == State.TERMINAL) return;
            attached = client != null;
            reconnectAttempt = 0;
            reconnectDelayOverrideMs = null;
            cancelReconnectLocked();
        }
        if (attached) teardown();
        connectOnce();
    }

    private void handleError(WebSocketClient source, Exception exception) {
        synchronized (stateLock) {
            if (source != client || state == State.TERMINAL) return;
            detachClientLocked();
            state = State.DISCONNECTED;
        }
        safeClose(source);
        logger.debug("[Realtime] WebSocket error: " + exception.getMessage());
        notifyListeners(ConnectionListener::onDisconnected);
        scheduleReconnect();
    }

    private void heartbeatTick(WebSocketClient target) {
        if (!isCurrent(target)) return;
        if (System.currentTimeMillis() - lastInboundFrameMillis > INBOUND_LIVENESS_TIMEOUT_MILLIS) {
            logger.debug("[Realtime] No frames received within "
                + (INBOUND_LIVENESS_TIMEOUT_MILLIS / 1000) + "s; forcing reconnect");
            teardown();
            scheduleReconnect();
            return;
        }
        resetBackoffWhileConnected();
        sendHeartbeat(target);
    }

    private void resetBackoffWhileConnected() {
        synchronized (stateLock) {
            if (state == State.CONNECTED) reconnectAttempt = 0;
        }
    }

    private void teardown() {
        WebSocketClient open;
        synchronized (stateLock) {
            if (state == State.TERMINAL) return;
            open = detachClientLocked();
            state = State.DISCONNECTED;
        }
        safeClose(open);
        notifyListeners(ConnectionListener::onDisconnected);
    }

    private void notifyListeners(Consumer<ConnectionListener> notification) {
        for (ConnectionListener listener : listeners) {
            try {
                notification.accept(listener);
            } catch (RuntimeException failure) {
                logger.warning("[Realtime] A connection listener failed", failure);
            }
        }
    }

    private @Nullable WebSocketClient detachClientLocked() {
        WebSocketClient detached = client;
        client = null;
        cancelHeartbeatLocked();
        cancelHandshakeDeadlineLocked();
        return detached;
    }

    private void cancelHandshakeDeadlineLocked() {
        Runnable cancel = handshakeDeadlineCancel;
        if (cancel != null) {
            cancel.run();
            handshakeDeadlineCancel = null;
        }
    }

    private void cancelHeartbeatLocked() {
        Runnable cancel = heartbeatCancel;
        if (cancel != null) {
            cancel.run();
            heartbeatCancel = null;
        }
    }

    private void cancelReconnectLocked() {
        Runnable cancel = reconnectCancel;
        if (cancel != null) {
            cancel.run();
            reconnectCancel = null;
        }
    }

    private static void safeClose(@Nullable WebSocketClient target) {
        if (target == null) return;
        try {
            target.close();
        } catch (Exception ignored) {
        }
    }

    private static void abort(WebSocketClient target) {
        try {
            target.closeConnection(CloseFrame.ABNORMAL_CLOSE, "handshake timeout");
        } catch (Exception ignored) {
        }
    }

    private void scheduleReconnect() {
        synchronized (stateLock) {
            if (state == State.TERMINAL || reconnectCancel != null) return;
            try {
                reconnectCancel = Scheduling.after(executor, this::connectOnce, nextReconnectDelayLocked(), TimeUnit.MILLISECONDS, logger);
            } catch (RejectedExecutionException e) {
                if (debugMode) logger.warning("[Realtime] Reconnect rejected: " + e.getMessage());
            }
        }
    }

    private long nextReconnectDelayLocked() {
        Long override = reconnectDelayOverrideMs;
        if (override != null) {
            reconnectDelayOverrideMs = null;
            return advisedReconnectDelayMs(override);
        }
        int attempt = Math.min(reconnectAttempt++, 5);
        long baseDelay = Math.min(MAX_RECONNECT_DELAY_MS, timings.getInitialReconnectDelayMillis() << attempt);
        long jitter = random.nextInt((int) Math.min(baseDelay, 1000L) + 1);
        return baseDelay + jitter;
    }

    private long advisedReconnectDelayMs(long retryAfterMs) {
        long cappedDelay = capAdvisedReconnectDelayMs(retryAfterMs);
        long jitterBound = Math.max(1L, Math.min(cappedDelay, 1000L));
        return cappedDelay + random.nextInt((int) jitterBound + 1);
    }

    static long capAdvisedReconnectDelayMs(long retryAfterMs) {
        return Math.max(0L, Math.min(retryAfterMs, MAX_ADVISED_RECONNECT_DELAY_MS));
    }

    static Optional<TerminationReason> terminationForClose(int code) {
        RealtimeCloseCode closeCode = RealtimeCloseCode.forNumber(code);
        if (closeCode == null) return Optional.empty();
        switch (closeCode) {
            case REALTIME_CLOSE_CODE_DISABLED:
                return Optional.of(TerminationReason.DISABLED_BY_BACKEND);
            case REALTIME_CLOSE_CODE_AUTHENTICATION_FAILED:
                return Optional.of(TerminationReason.CREDENTIALS_REJECTED);
            case REALTIME_CLOSE_CODE_UNSUPPORTED_PROTOCOL:
                return Optional.of(TerminationReason.PROTOCOL_UNSUPPORTED);
            case REALTIME_CLOSE_CODE_PROTOCOL_VIOLATION:
                return Optional.of(TerminationReason.PROTOCOL_VIOLATION);
            default:
                return Optional.empty();
        }
    }

    static boolean isRateLimitedClose(int code) {
        return code == RealtimeCloseCode.REALTIME_CLOSE_CODE_RATE_LIMITED.getNumber();
    }

    private void onBackendError(gg.modl.proto.modl.v1.Error error) {
        if (error.hasServerVersion()) advertisedServerVersion = error.getServerVersion();
        logger.debug("[Realtime] Backend error " + error.getCode() + ": " + error.getMessage());
    }

    static boolean isSessionReplacedClose(int code) {
        return code == RealtimeCloseCode.REALTIME_CLOSE_CODE_SESSION_REPLACED.getNumber();
    }

    static boolean isVersionMismatchClose(int code) {
        return code == RealtimeCloseCode.REALTIME_CLOSE_CODE_VERSION_MISMATCH.getNumber();
    }

    VersionMismatchFailure versionMismatch(String advertisedVersion) {
        String serverVersion = ReleaseVersion.tryParse(advertisedVersion) == null ? "" : advertisedVersion;
        return connections.mismatchWith(serverVersion);
    }

    private RealtimeEnvelope buildClientHello() {
        ClientHello.Builder hello = ClientHello.newBuilder()
            .setClientKind(ClientKind.CLIENT_KIND_MINECRAFT_PLUGIN)
            .setProtocolVersion(protocolVersion)
            .setServerRole(role)
            .setPluginVersion(PluginInfo.VERSION)
            .addAllSupportedTopics(topics);
        String name = serverName.get();
        if (name != null && !name.trim().isEmpty()) {
            hello.setServerName(name);
        }
        if (serverInstanceId != null) {
            hello.setServerInstanceId(serverInstanceId);
        }
        return baseEnvelope().setClientHello(hello).build();
    }

    private RealtimeEnvelope buildSubscribe() {
        return baseEnvelope()
            .setSubscribe(Subscribe.newBuilder().addAllTopics(topics))
            .build();
    }

    private RealtimeEnvelope heartbeat(long sequence) {
        return baseEnvelope()
            .setHeartbeat(Heartbeat.newBuilder().setSequence(sequence))
            .build();
    }

    private void sendHeartbeat(WebSocketClient target) {
        send(target, heartbeat(heartbeatSequence.incrementAndGet()));
    }

    private RealtimeEnvelope.Builder baseEnvelope() {
        return RealtimeEnvelope.newBuilder().setProtocolVersion(protocolVersion);
    }

    private boolean send(WebSocketClient target, RealtimeEnvelope envelope) {
        if (isTerminated() || target == null || !target.isOpen()) return false;
        try {
            target.send(envelope.toByteArray());
            return true;
        } catch (WebsocketNotConnectedException closed) {
            return false;
        } catch (Exception e) {
            logger.warning("[Realtime] Failed to send WebSocket frame: " + e.getMessage());
            return false;
        }
    }
}
