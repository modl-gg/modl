package gg.modl.backend.player.controller;

import gg.modl.backend.infrastructure.proto.ProtobufMediaTypes;
import gg.modl.backend.infrastructure.rest.RESTMappingV3;
import gg.modl.backend.infrastructure.rest.RequestUtil;
import gg.modl.backend.player.service.MinecraftSyncService;
import gg.modl.backend.player.service.SyncProtoFactory;
import gg.modl.backend.player.dto.response.SyncResult;
import gg.modl.backend.server.connection.ConnectedServerRegistry;
import gg.modl.backend.server.connection.ServerIdentity;
import gg.modl.backend.server.data.Server;
import gg.modl.proto.modl.v1.SyncRequest;
import gg.modl.proto.modl.v1.SyncResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import gg.modl.update.CompatibilityHeaders;

@RestController
@RequestMapping(RESTMappingV3.PREFIX_MINECRAFT)
@RequiredArgsConstructor
public class MinecraftSyncV3Controller {
    private final MinecraftSyncService minecraftSyncService;
    private final SyncProtoFactory syncProtoFactory;
    private final ConnectedServerRegistry connectedServerRegistry;

    @PostMapping(
        value = "/players/sync",
        consumes = ProtobufMediaTypes.APPLICATION_X_PROTOBUF_VALUE,
        produces = ProtobufMediaTypes.APPLICATION_X_PROTOBUF_VALUE
    )
    public ResponseEntity<SyncResponse> sync(
        @RequestBody @Valid SyncRequest request,
        HttpServletRequest httpRequest
    ) {
        Server server = RequestUtil.getRequestServer(httpRequest);
        connectedServerRegistry.recordHeartbeat(ServerIdentity.of(httpRequest), MinecraftSyncProtoMapper.toHeartbeat(request,
            httpRequest.getHeader(CompatibilityHeaders.PLUGIN_VERSION)));
        SyncResult response = minecraftSyncService.sync(
            server,
            request.getLastSyncTimestamp(),
            MinecraftSyncProtoMapper.toOnlinePlayers(request),
            request.hasServerName() ? request.getServerName() : null
        );

        return ResponseEntity.ok(syncProtoFactory.toSyncResponse(response));
    }
}
