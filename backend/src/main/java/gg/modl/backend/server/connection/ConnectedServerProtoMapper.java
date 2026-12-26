package gg.modl.backend.server.connection;

import gg.modl.backend.infrastructure.proto.ProtoMapperSupport;
import gg.modl.backend.infrastructure.proto.ServerCompatibilityProto;
import gg.modl.proto.modl.v1.ConnectedServersResponse;
import java.util.List;

final class ConnectedServerProtoMapper {
    private ConnectedServerProtoMapper() {
    }

    static ConnectedServersResponse toResponse(List<ConnectedServer> servers, String modlVersion) {
        ConnectedServersResponse.Builder response = ConnectedServersResponse.newBuilder().setModlVersion(modlVersion);
        servers.forEach(server -> response.addServers(toProto(server)));
        return response.build();
    }

    private static gg.modl.proto.modl.v1.ConnectedServer toProto(ConnectedServer server) {
        gg.modl.proto.modl.v1.ConnectedServer.Builder proto = gg.modl.proto.modl.v1.ConnectedServer.newBuilder()
            .setInstanceId(server.instanceId())
            .setName(server.name())
            .setPlatform(server.platform())
            .setPluginVersion(server.pluginVersion())
            .setServerVersion(server.serverVersion())
            .setOnlinePlayers(server.onlinePlayers())
            .setLastSeen(ProtoMapperSupport.toTimestamp(server.lastSeen().toEpochMilli()))
            .setRole(server.role())
            .setHubConnected(server.hubConnected())
            .setCompatibility(ServerCompatibilityProto.of(server.compatibility()));
        if (server.keyName() != null) {
            proto.setKeyName(server.keyName());
        }
        if (server.features() != null) {
            proto.setFeatures(server.features().toProto());
        }
        return proto.build();
    }
}
