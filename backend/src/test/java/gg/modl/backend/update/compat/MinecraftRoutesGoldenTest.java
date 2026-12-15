package gg.modl.backend.update.compat;

import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.infrastructure.rest.ApiVersion;
import gg.modl.backend.infrastructure.rest.ClassifiedRoute;
import gg.modl.backend.infrastructure.rest.RouteGroups;
import gg.modl.backend.network.NetworkRolePolicy;
import gg.modl.backend.support.ControllerRoutes;
import gg.modl.proto.modl.v1.ServerRole;
import gg.modl.proto.modl.v1.Topic;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import org.junit.jupiter.api.Test;

class MinecraftRoutesGoldenTest {
    private static final String GOLDEN = "/golden/minecraft-routes.txt";
    private static final Set<ApiVersion> PLUGIN_VERSIONS = Set.of(ApiVersion.V2, ApiVersion.V3);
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

    private static List<String> currentSurface() throws ClassNotFoundException {
        List<ControllerRoutes.Route> pluginRoutes = ControllerRoutes.everyController(method -> true).stream()
            .filter(route -> isPluginRoute(RouteGroups.classifyPath(route.path())))
            .toList();
        List<String> lines = new ArrayList<>(ControllerRoutes.sortedLines(pluginRoutes));
        for (ServerRole role : PLUGIN_ROLES) {
            NetworkRolePolicy.topicsFor(role).stream()
                .sorted((left, right) -> Integer.compare(left.getNumber(), right.getNumber()))
                .map(topic -> topicLine(role, topic))
                .forEach(lines::add);
        }
        return lines;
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
