package gg.modl.backend.update.compat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import gg.modl.backend.infrastructure.rest.ApiVersion;
import gg.modl.backend.infrastructure.rest.ClassifiedRoute;
import gg.modl.backend.infrastructure.rest.RESTMappingV1;
import gg.modl.backend.infrastructure.rest.RequestAttribute;
import gg.modl.backend.infrastructure.rest.RouteGroups;
import gg.modl.backend.network.NetworkRolePolicy;
import gg.modl.backend.replay.controller.MinecraftReplayController;
import gg.modl.backend.replay.dto.InitReplayUploadRequest;
import gg.modl.backend.replay.dto.InitReplayUploadResponse;
import gg.modl.backend.replay.service.ReplayConfirmation;
import gg.modl.backend.replay.service.ReplayConfirmationService;
import gg.modl.backend.replay.service.ReplayService;
import gg.modl.backend.support.ControllerRoutes;
import gg.modl.backend.support.TestServers;
import gg.modl.proto.modl.v1.ServerRole;
import gg.modl.proto.modl.v1.Topic;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

class MinecraftRoutesGoldenTest {
    private static final String GOLDEN = "/golden/minecraft-routes.txt";
    private static final Set<ApiVersion> PLUGIN_VERSIONS = Set.of(ApiVersion.V2, ApiVersion.V3);
    private static final Set<String> V1_ROUTES_THE_PLUGIN_CALLS = Set.of(
        "GET /v1/minecraft/migration/jobs/latest",
        "GET /v1/minecraft/migration/jobs/{jobId}",
        "GET /v1/minecraft/players/{uuid}/chat-logs",
        "GET /v1/minecraft/players/{uuid}/command-logs",
        "GET /v1/minecraft/players/{uuid}/standing",
        "POST /v1/minecraft/migration/jobs",
        "POST /v1/minecraft/migration/jobs/{jobId}/end",
        "POST /v1/minecraft/migration/jobs/{jobId}/progress",
        "POST /v1/minecraft/panel/link-account",
        "POST /v1/minecraft/panel/login-link",
        "POST /v1/minecraft/replays/confirm/{replayId}",
        "POST /v1/minecraft/replays/upload",
        "POST /v1/minecraft/staff/2fa/generate",
        "PUT /v1/minecraft/migration/jobs/{jobId}/file");
    private static final String REPLAY_ID = "replay-1";
    private static final List<ServerRole> PLUGIN_ROLES = List.of(ServerRole.SERVER_ROLE_CORE, ServerRole.SERVER_ROLE_MEMBER);

    @Test
    void thePluginSurfaceIsPinned() throws IOException, ClassNotFoundException {
        List<String> current = currentSurface();

        assertThat(current)
            .withFailMessage(() -> "The plugin routes or realtime topics changed. A removed or renamed line breaks released "
                + "plugins of this MAJOR.MINOR. When the change is deliberate, replace src/test/resources" + GOLDEN
                + " with:\n" + String.join("\n", current))
            .isEqualTo(golden());
    }

    @Test
    void everyV1RouteThePluginCallsIsServed() throws ClassNotFoundException {
        assertThat(minecraftRouteLines()).containsAll(V1_ROUTES_THE_PLUGIN_CALLS);
    }

    private static List<String> currentSurface() throws ClassNotFoundException {
        List<String> lines = new ArrayList<>(minecraftRouteLines().stream()
            .filter(line -> V1_ROUTES_THE_PLUGIN_CALLS.contains(line) || isPluginRoute(RouteGroups.classifyPath(pathOf(line))))
            .toList());
        lines.addAll(replayUploadResponseLines());
        for (ServerRole role : PLUGIN_ROLES) {
            NetworkRolePolicy.topicsFor(role).stream()
                .sorted((left, right) -> Integer.compare(left.getNumber(), right.getNumber()))
                .map(topic -> topicLine(role, topic))
                .forEach(lines::add);
        }
        return lines;
    }

    private static List<String> replayUploadResponseLines() {
        ReplayService replays = mock(ReplayService.class);
        when(replays.initUpload(any(), anyString(), anyLong(), any(), any()))
            .thenReturn(new InitReplayUploadResponse(REPLAY_ID, "https://storage.invalid/upload", "PUT", Map.of()));
        ReplayConfirmationService confirmations = mock(ReplayConfirmationService.class);
        when(confirmations.confirmUpload(any(), anyString())).thenReturn(ReplayConfirmation.CONFIRMED);
        MinecraftReplayController controller = new MinecraftReplayController(replays, confirmations);
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setAttribute(RequestAttribute.SERVER, TestServers.server("Server", "owner@example.com"));
        List<String> lines = new ArrayList<>();
        lines.addAll(responseLines("POST " + RESTMappingV1.MINECRAFT_REPLAYS + "/upload",
            controller.initUpload(new InitReplayUploadRequest("1.21.11", 1, null, null), request).getBody()));
        lines.addAll(responseLines("POST " + RESTMappingV1.MINECRAFT_REPLAYS + "/confirm/{replayId}",
            controller.confirmUpload(REPLAY_ID, request).getBody()));
        return lines;
    }

    private static List<String> responseLines(String route, Map<String, Object> body) {
        return body.keySet().stream().sorted().map(field -> "RESPONSE " + route + " " + field).toList();
    }

    private static List<String> minecraftRouteLines() throws ClassNotFoundException {
        return ControllerRoutes.sortedLines(ControllerRoutes.everyController(method -> true).stream()
            .filter(route -> RouteGroups.classifyPath(route.path()).isMinecraftApi())
            .toList());
    }

    private static String pathOf(String routeLine) {
        return routeLine.substring(routeLine.indexOf(' ') + 1);
    }

    private static boolean isPluginRoute(ClassifiedRoute route) {
        return route.isMinecraftApi() && PLUGIN_VERSIONS.contains(route.apiVersion());
    }

    private static String topicLine(ServerRole role, Topic topic) {
        return "TOPIC " + role.name() + " " + topic.name() + " " + topic.getNumber();
    }

    private static List<String> golden() throws IOException {
        try (InputStream input = MinecraftRoutesGoldenTest.class.getResourceAsStream(GOLDEN)) {
            return new String(Objects.requireNonNull(input, GOLDEN).readAllBytes(), StandardCharsets.UTF_8).lines().toList();
        }
    }
}
