package gg.modl.backend.update.compat;

import gg.modl.backend.infrastructure.rest.RESTMappingV2;
import gg.modl.backend.infrastructure.rest.RouteGroups;
import gg.modl.backend.network.NetworkRolePolicy;
import gg.modl.proto.modl.v1.ServerRole;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

final class StartupRole {
    static final int MAX_BODY_BYTES = 8 * 1024;
    private static final String FIELD = "serverRole";

    private StartupRole() {
    }

    static ServerRole claimedIn(HttpServletRequest request) {
        if (!RouteGroups.classify(request).path().equals(RESTMappingV2.MINECRAFT_STARTUP)) {
            return ServerRole.SERVER_ROLE_UNSPECIFIED;
        }
        try {
            byte[] body = request.getInputStream().readNBytes(MAX_BODY_BYTES + 1);
            return body.length > MAX_BODY_BYTES ? ServerRole.SERVER_ROLE_UNSPECIFIED : claimedIn(JsonMapper.shared().readTree(body));
        } catch (IOException | JacksonException unreadable) {
            return ServerRole.SERVER_ROLE_UNSPECIFIED;
        }
    }

    private static ServerRole claimedIn(JsonNode startup) {
        return startup.isObject() ? NetworkRolePolicy.requestedRole(startup.path(FIELD).asString("")) : ServerRole.SERVER_ROLE_UNSPECIFIED;
    }
}
