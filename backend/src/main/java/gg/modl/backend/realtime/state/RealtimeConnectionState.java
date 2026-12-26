package gg.modl.backend.realtime.state;

import gg.modl.backend.realtime.auth.RealtimeClientKind;
import gg.modl.backend.realtime.auth.RealtimePrincipal;
import gg.modl.proto.modl.v1.Topic;
import org.jspecify.annotations.Nullable;
import java.time.Clock;
import java.time.Instant;
import java.util.EnumSet;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import org.springframework.web.socket.CloseStatus;

public class RealtimeConnectionState {
    private final String connectionId = UUID.randomUUID().toString();
    private final Clock clock;
    private final Instant connectedAt;
    private final Set<Topic> subscriptions = EnumSet.noneOf(Topic.class);
    private final Set<Topic> requestedTopics = EnumSet.noneOf(Topic.class);
    private final RealtimeOutbox outbox;
    private final RealtimeFrameAssembler inboundFrames = new RealtimeFrameAssembler();
    private final AtomicLong outboundHeartbeatSequence = new AtomicLong();
    private final AtomicReference<@Nullable CloseStatus> closeDecision = new AtomicReference<>();
    private volatile Instant lastHeartbeat;
    private volatile @Nullable RealtimePrincipal principal;
    private volatile boolean closing;
    private volatile @Nullable Instant terminalSince;

    public RealtimeConnectionState(RealtimeOutbox outbox, Clock clock) {
        this.outbox = outbox;
        this.clock = clock;
        this.connectedAt = clock.instant();
        this.lastHeartbeat = connectedAt;
    }

    public String getConnectionId() {
        return connectionId;
    }

    public Instant getConnectedAt() {
        return connectedAt;
    }

    public boolean isAuthenticated() {
        return principal != null;
    }

    public void authenticate(RealtimePrincipal principal) {
        this.principal = principal;
    }

    public boolean isClosing() {
        return closing;
    }

    public void markClosing() {
        closing = true;
    }

    public boolean decideClose(CloseStatus status) {
        return closeDecision.compareAndSet(null, status);
    }

    public CloseStatus decidedClose(CloseStatus fallback) {
        CloseStatus decided = closeDecision.get();
        return decided != null ? decided : fallback;
    }

    public void markTerminal() {
        if (terminalSince == null) {
            terminalSince = clock.instant();
        }
    }

    @Nullable
    public Instant getTerminalSince() {
        return terminalSince;
    }

    public RealtimePrincipal getPrincipal() {
        RealtimePrincipal authenticated = principal;
        if (authenticated == null) {
            throw new IllegalStateException("Realtime connection " + connectionId + " has no principal before its ClientHello");
        }
        return authenticated;
    }

    @Nullable
    public RealtimeClientKind getClientKind() {
        RealtimePrincipal authenticated = principal;
        return authenticated != null ? authenticated.clientKind() : null;
    }

    public void request(Set<Topic> topics) {
        synchronized (subscriptions) {
            requestedTopics.addAll(topics);
        }
    }

    public Set<Topic> requestedTopics() {
        synchronized (subscriptions) {
            return Set.copyOf(requestedTopics);
        }
    }

    public Set<Topic> getSubscriptions() {
        synchronized (subscriptions) {
            return Set.copyOf(subscriptions);
        }
    }

    public void subscribe(Topic topic) {
        synchronized (subscriptions) {
            subscriptions.add(topic);
        }
    }

    public void unsubscribe(Topic topic) {
        synchronized (subscriptions) {
            subscriptions.remove(topic);
        }
    }

    public boolean isSubscribedTo(Topic topic) {
        synchronized (subscriptions) {
            return subscriptions.contains(topic);
        }
    }

    public Instant getLastHeartbeat() {
        return lastHeartbeat;
    }

    public void recordHeartbeat() {
        lastHeartbeat = clock.instant();
    }

    public long nextOutboundHeartbeatSequence() {
        return outboundHeartbeatSequence.incrementAndGet();
    }

    public RealtimeOutbox outbox() {
        return outbox;
    }

    public RealtimeFrameAssembler inboundFrames() {
        return inboundFrames;
    }
}
