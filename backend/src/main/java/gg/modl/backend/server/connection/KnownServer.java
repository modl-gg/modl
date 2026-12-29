package gg.modl.backend.server.connection;

import gg.modl.backend.instance.MinecraftCredential;
import gg.modl.backend.network.LiveNetworkSession;
import gg.modl.backend.update.compat.RefusedServers.RefusedServer;
import gg.modl.proto.modl.v1.ServerRole;
import gg.modl.update.plugin.PluginUpdateReport;
import java.time.Instant;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

public record KnownServer(
    String id,
    String name,
    String platform,
    String pluginVersion,
    ServerRole role,
    MinecraftCredential credential,
    Contact contact,
    @Nullable PluginUpdateReport update,
    Instant firstSeen,
    Instant lastSeen
) {
    public enum Contact {
        HUB,
        POLLING,
        REFUSED,
        GONE
    }

    static KnownServer live(LiveNetworkSession live, @Nullable ConnectedServer reported, @Nullable PluginUpdateReport update, Instant now) {
        String name = live.name().isEmpty() && reported != null ? reported.name() : live.name();
        Instant firstSeen = reported != null && reported.firstSeen().isBefore(live.connectedAt()) ? reported.firstSeen() : live.connectedAt();
        return new KnownServer(ServerId.of(live).fingerprint(), name, reported == null ? "" : reported.platform(), live.pluginVersion(), live.role(),
            live.credential(), Contact.HUB, update, firstSeen, now);
    }

    static KnownServer reported(ConnectedServer server, boolean polling, @Nullable PluginUpdateReport update) {
        return new KnownServer(ServerId.of(server).fingerprint(), server.name(), server.platform(), server.pluginVersion(), server.role(),
            server.identity().credential(), polling ? Contact.POLLING : Contact.GONE, polling ? update : null, server.firstSeen(), server.lastSeen());
    }

    static KnownServer refused(RefusedServer server, boolean calling) {
        return new KnownServer(ServerId.of(server).fingerprint(), Objects.requireNonNullElse(server.keyName(), ""), server.platform(), server.pluginVersion(), server.role(),
            server.credential(), calling ? Contact.REFUSED : Contact.GONE, server.update(), server.firstRefusedAt(), server.refusedAt());
    }

    public boolean connected() {
        return contact != Contact.GONE;
    }

    public boolean isCore() {
        return role == ServerRole.SERVER_ROLE_CORE;
    }

    public boolean hostsThePanel() {
        return credential.isPanelHost();
    }

    KnownServer named(String known) {
        return new KnownServer(id, known, platform, pluginVersion, role, credential, contact, update, firstSeen, lastSeen);
    }

    boolean replaces(KnownServer earlier) {
        if (this == earlier || earlier.contact == Contact.HUB || earlier.contact == Contact.POLLING || !isSameServerAs(earlier)) {
            return false;
        }
        return firstSeen.isAfter(earlier.isNamedMember() ? earlier.firstSeen : earlier.lastSeen);
    }

    private boolean isNamedMember() {
        return role == ServerRole.SERVER_ROLE_MEMBER && !name.isEmpty();
    }

    private boolean isSameServerAs(KnownServer other) {
        if (!credential.isSameKeyAs(other.credential)) {
            return false;
        }
        if (role != other.role && role != ServerRole.SERVER_ROLE_UNSPECIFIED && other.role != ServerRole.SERVER_ROLE_UNSPECIFIED) {
            return false;
        }
        if (!name.isEmpty() && !other.name.isEmpty()) {
            return name.equalsIgnoreCase(other.name);
        }
        return platform.isEmpty() || other.platform.isEmpty() || platform.equalsIgnoreCase(other.platform);
    }
}
