package gg.modl.backend.player.controller;

import gg.modl.backend.infrastructure.authorization.MemberAccessible;
import gg.modl.backend.infrastructure.rest.RESTMappingV2;
import gg.modl.backend.network.NetworkRolePolicy;
import gg.modl.backend.player.dto.response.StartupView;
import gg.modl.backend.player.service.MinecraftStartupService;
import gg.modl.backend.server.connection.ServerIdentity;
import gg.modl.backend.server.connection.ServerStartupReport;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class MinecraftStartupController {
    private final MinecraftStartupService minecraftStartupService;

    @PostMapping(RESTMappingV2.MINECRAFT_STARTUP)
    @MemberAccessible
    public ResponseEntity<StartupView> startup(@RequestBody(required = false) @Nullable StartupRequest body,
                                               HttpServletRequest httpRequest) {
        StartupRequest request = body == null ? StartupRequest.EMPTY : body;
        return ResponseEntity.ok(minecraftStartupService.handleStartup(ServerIdentity.of(httpRequest), ServerStartupReport.of(
            request.pluginVersion(), request.platformType(), request.serverVersion(), NetworkRolePolicy.requestedRole(request.serverRole())),
            request.serverInstanceId()));
    }

    public record StartupRequest(@Nullable String pluginVersion, @Nullable String platformType, @Nullable String serverVersion,
                                 @Nullable String serverRole, @Nullable String serverInstanceId) {
        static final StartupRequest EMPTY = new StartupRequest(null, null, null, null, null);
    }
}
