package gg.modl.backend.network;

import gg.modl.backend.instance.MinecraftCredential;
import gg.modl.backend.realtime.auth.RealtimePrincipal;
import gg.modl.backend.realtime.state.RealtimeConnectionState;
import gg.modl.proto.modl.v1.ServerRole;
import gg.modl.proto.modl.v1.Topic;
import gg.modl.update.plugin.PluginUpdateReport;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicReference;
import org.jspecify.annotations.Nullable;
import org.springframework.web.socket.WebSocketSession;

public final class NetworkSession {
    private final WebSocketSession socket;
    private final RealtimeConnectionState state;
    private final RealtimePrincipal principal;
    private final Instant connectedAt;
    private final SessionRates rates;
    private final LostReports lostReports;
    private final AtomicReference<@Nullable Boolean> proxyCommandsGrant = new AtomicReference<>();
    private volatile int onlinePlayers;
    private volatile List<ProxyServer> proxyServers = List.of();
    private volatile @Nullable FeatureStatus features;
    private volatile @Nullable PluginUpdateReport update;
    private volatile boolean welcomed;

    NetworkSession(WebSocketSession socket, RealtimeConnectionState state, RealtimePrincipal principal, Clock clock) {
        this.socket = socket;
        this.state = state;
        this.principal = principal;
        this.connectedAt = clock.instant();
        this.rates = new SessionRates(clock);
        this.lostReports = new LostReports(clock);
    }

    public String connectionId() {
        return state.getConnectionId();
    }

    public String instanceId() {
        return principal.serverInstanceId() != null ? principal.serverInstanceId() : state.getConnectionId();
    }

    public String name() {
        return principal.serverName() != null ? principal.serverName() : "";
    }

    boolean isNamed(String serverName) {
        return !name().isEmpty() && name().toLowerCase(Locale.ROOT).equals(serverName.toLowerCase(Locale.ROOT));
    }

    CoreIdentity coreIdentity() {
        return new CoreIdentity(keyId(), name().toLowerCase(Locale.ROOT));
    }

    public ServerRole role() {
        return principal.role();
    }

    public boolean isMember() {
        return principal.isNetworkMember();
    }

    public boolean isCore() {
        return principal.isNetworkCore();
    }

    boolean hearsItsOwnPlayers() {
        return isCore() && subscribedTo(Topic.TOPIC_NETWORK_VOICE) && !subscribedTo(Topic.TOPIC_NETWORK_MEMBER_ACTIONS);
    }

    public boolean holdsFullCredential() {
        return principal.holdsFullCredential();
    }

    @Nullable
    public String keyId() {
        return principal.credential() != null ? principal.credential().keyId() : null;
    }

    boolean usesInstanceKey() {
        return principal.credential() != null && principal.credential().source() == MinecraftCredential.Source.INSTANCE_KEY;
    }

    @Nullable
    public String keyName() {
        return principal.credential() != null ? principal.credential().keyName() : null;
    }

    public String pluginVersion() {
        return principal.pluginVersion() != null ? principal.pluginVersion() : "";
    }

    public boolean subscribedTo(Topic topic) {
        return state.isSubscribedTo(topic);
    }

    public boolean isOpen() {
        return welcomed && !isEnded();
    }

    boolean isEnded() {
        return !socket.isOpen() || state.isClosing();
    }

    void welcome() {
        welcomed = true;
    }

    public boolean proxyCommandsGranted() {
        return holdsFullCredential() || Boolean.TRUE.equals(proxyCommandsGrant.get());
    }

    void initializeProxyCommandsGrant(boolean granted) {
        proxyCommandsGrant.compareAndSet(null, granted);
    }

    void changeProxyCommandsGrant(boolean granted) {
        proxyCommandsGrant.set(granted);
    }

    public int onlinePlayers() {
        return onlinePlayers;
    }

    boolean reportOnlinePlayers(int count) {
        int previous = onlinePlayers;
        onlinePlayers = count;
        return previous != count;
    }

    void reportProxyServers(List<ProxyServer> servers) {
        proxyServers = List.copyOf(servers);
    }

    void reportFeatures(FeatureStatus reported) {
        features = reported;
    }

    void reportUpdate(PluginUpdateReport reported) {
        update = reported;
    }

    public Instant connectedAt() {
        return connectedAt;
    }

    SessionRates rates() {
        return rates;
    }

    LostReports lostReports() {
        return lostReports;
    }

    WebSocketSession socket() {
        return socket;
    }

    RealtimeConnectionState state() {
        return state;
    }

    LiveNetworkSession toLiveView() {
        return new LiveNetworkSession(instanceId(), name(), role(), Objects.requireNonNull(principal.credential()),
            pluginVersion(), onlinePlayers, connectedAt, proxyServers, features, update);
    }
}
