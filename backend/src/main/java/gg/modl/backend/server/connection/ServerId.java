package gg.modl.backend.server.connection;

import gg.modl.backend.infrastructure.util.DigestUtils;
import gg.modl.backend.instance.MinecraftCredential;
import gg.modl.backend.network.LiveNetworkSession;
import gg.modl.backend.update.compat.RefusedServers.RefusedServer;
import gg.modl.proto.modl.v1.ServerRole;

record ServerId(String key, ServerRole role, String instanceId) {
    static ServerId of(MinecraftCredential credential, ServerRole role, String instanceId) {
        return new ServerId(credential.keyIdentity(), role, instanceId);
    }

    static ServerId of(LiveNetworkSession live) {
        return of(live.credential(), live.role(), live.instanceId());
    }

    static ServerId of(ConnectedServer server) {
        return of(server.identity().credential(), server.role(), server.instanceId());
    }

    static ServerId of(RefusedServer server) {
        return of(server.credential(), server.role(), server.bootId());
    }

    String fingerprint() {
        return DigestUtils.sha256Hex(key + '|' + role.name() + '|' + instanceId);
    }

    boolean hasTheKeyOf(ServerId other) {
        return key.equals(other.key);
    }
}
