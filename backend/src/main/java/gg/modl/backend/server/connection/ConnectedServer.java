package gg.modl.backend.server.connection;

import gg.modl.backend.network.FeatureStatus;
import gg.modl.backend.network.LiveNetworkSession;
import gg.modl.backend.realtime.auth.RealtimePrincipal;
import gg.modl.backend.update.compat.PluginCompatibilityPolicy;
import gg.modl.backend.update.compat.RefusedServers.RefusedServer;
import gg.modl.proto.modl.v1.ServerRole;
import gg.modl.update.version.VersionCompatibility;
import java.time.Instant;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

public record ConnectedServer(
    String instanceId,
    ServerIdentity identity,
    String name,
    String platform,
    String pluginVersion,
    String serverVersion,
    int onlinePlayers,
    Instant firstSeen,
    Instant lastSeen,
    ServerRole role,
    boolean hubConnected,
    boolean leftHub,
    VersionCompatibility compatibility,
    @Nullable FeatureStatus features
) {
    static ConnectedServer started(String instanceId, ServerIdentity identity, ServerStartupReport report, Instant now) {
        return new ConnectedServer(instanceId, identity, Objects.requireNonNullElse(identity.credential().keyName(), ""), report.platform(),
            report.pluginVersion(), report.serverVersion(), 0, now, now, report.role(), false, false,
            VersionCompatibility.UNKNOWN, null);
    }

    ConnectedServer continuing(ConnectedServer known) {
        return new ConnectedServer(instanceId, identity.continuing(known.identity), known.name.isEmpty() ? name : known.name, platform,
            pluginVersion, serverVersion, known.onlinePlayers, known.firstSeen, lastSeen, role, hubConnected, false,
            compatibility, features);
    }

    static ConnectedServer firstHeartbeat(ServerId id, ServerIdentity identity, ServerHeartbeat heartbeat, Instant now) {
        return new ConnectedServer(id.instanceId(), identity, "", "", "", "", 0, now, now, id.role(), false, false,
            VersionCompatibility.UNKNOWN, null)
            .withHeartbeat(identity, heartbeat, now);
    }

    ConnectedServer withHeartbeat(ServerIdentity caller, ServerHeartbeat heartbeat, Instant now) {
        return new ConnectedServer(instanceId, caller.continuing(identity), heartbeat.name().isEmpty() ? name : heartbeat.name(), platform,
            heartbeat.pluginVersion().isEmpty() ? pluginVersion : heartbeat.pluginVersion(), serverVersion,
            heartbeat.onlinePlayers(), firstSeen, now, role, hubConnected, false, compatibility, features);
    }

    static ConnectedServer disconnected(ServerId id, ServerIdentity identity, RealtimePrincipal principal, Instant now) {
        return new ConnectedServer(id.instanceId(), identity, "", "", "", "", 0, now, now, id.role(), false, true,
            VersionCompatibility.UNKNOWN, null).withLastConnection(principal, now);
    }

    ConnectedServer withLastConnection(RealtimePrincipal principal, Instant now) {
        return new ConnectedServer(instanceId, identity, principal.serverName() == null ? name : principal.serverName(), platform,
            principal.pluginVersion() == null ? pluginVersion : principal.pluginVersion(), serverVersion, onlinePlayers, firstSeen, now,
            role, false, true, compatibility, null);
    }

    ConnectedServer withHub(LiveNetworkSession live, Instant now) {
        return new ConnectedServer(instanceId, identity, live.name().isEmpty() ? name : live.name(), platform,
            live.pluginVersion().isEmpty() ? pluginVersion : live.pluginVersion(), serverVersion,
            live.onlinePlayers(), firstSeen, now, role, true, false, compatibility, live.features());
    }

    static ConnectedServer fromHub(LiveNetworkSession live, Instant now) {
        return new ConnectedServer(live.instanceId(), new ServerIdentity(live.credential(), null), live.name(), "", live.pluginVersion(), "",
            live.onlinePlayers(), live.connectedAt(), now, live.role(), true, false, VersionCompatibility.UNKNOWN, live.features());
    }

    static ConnectedServer refused(RefusedServer refused) {
        return new ConnectedServer(refused.bootId(), new ServerIdentity(refused.credential(), refused.bootId()), "", refused.platform(),
            refused.pluginVersion(), "", 0, refused.firstRefusedAt(), refused.refusedAt(), refused.role(), false, false,
            refused.compatibility(), null);
    }

    public @Nullable String keyName() {
        return identity.credential().keyName();
    }

    boolean pollsSince(Instant since) {
        return role != ServerRole.SERVER_ROLE_MEMBER && !leftHub && !lastSeen.isBefore(since);
    }

    ConnectedServer judgedBy(PluginCompatibilityPolicy policy) {
        return new ConnectedServer(instanceId, identity, name, platform, pluginVersion, serverVersion, onlinePlayers, firstSeen, lastSeen,
            role, hubConnected, leftHub, pluginVersion.isEmpty() ? VersionCompatibility.UNKNOWN : policy.compatibilityOf(pluginVersion), features);
    }
}
