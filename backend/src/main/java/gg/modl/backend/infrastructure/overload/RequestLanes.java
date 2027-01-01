package gg.modl.backend.infrastructure.overload;

import gg.modl.backend.infrastructure.rest.ClassifiedRoute;
import gg.modl.backend.infrastructure.rest.RESTMappingV1;
import gg.modl.backend.infrastructure.rest.RESTMappingV3;
import gg.modl.backend.infrastructure.rest.RequestHeader;
import gg.modl.backend.infrastructure.rest.RequestUtil;
import gg.modl.backend.instance.MinecraftCredentialVerifier;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class RequestLanes {
    private static final Set<String> READS = Set.of("GET", "HEAD");

    private final MinecraftCredentialVerifier credentialVerifier;
    private final PluginNetworks pluginNetworks;

    RequestLane laneOf(HttpServletRequest request, ClassifiedRoute route) {
        return switch (route.group()) {
            case PANEL -> RequestLane.PANEL;
            case PANEL_AUTH -> RequestLane.SIGN_IN;
            case REALTIME -> isRead(request) ? RequestLane.REALTIME : RequestLane.PUBLIC;
            case STATIC_CONTENT -> isRead(request) ? RequestLane.STATIC : RequestLane.PUBLIC;
            case STORAGE_OBJECT -> storageLane(request, route);
            case PUBLIC -> isRead(request) && isSharedFile(route) ? RequestLane.TRANSFER : RequestLane.PUBLIC;
            case MINECRAFT -> minecraftLane(request, route);
            default -> RequestLane.PUBLIC;
        };
    }

    boolean keepsConnection(HttpServletRequest request) {
        return !RequestUtil.isFromLocalPlugin(request) || hasPluginKey(request);
    }

    private boolean hasPluginKey(HttpServletRequest request) {
        return credentialVerifier.isValid(request.getHeader(RequestHeader.API_KEY));
    }

    private RequestLane storageLane(HttpServletRequest request, ClassifiedRoute route) {
        if (isRead(request)) {
            return RequestLane.TRANSFER;
        }
        if (!RequestBodyLimits.streams(route, request.getMethod())) {
            return RequestLane.PUBLIC;
        }
        return RequestUtil.isFromLocalPlugin(request) || pluginNetworks.contains(request.getRemoteAddr())
            ? RequestLane.PLUGIN_UPLOAD
            : RequestLane.TRANSFER;
    }

    private static boolean isSharedFile(ClassifiedRoute route) {
        return route.isChildOf(RESTMappingV1.PUBLIC_SHARED_REPLAYS) || route.isChildOf(RESTMappingV1.PUBLIC_SHARED_VOICE_CLIPS);
    }

    private RequestLane minecraftLane(HttpServletRequest request, ClassifiedRoute route) {
        if (!hasPluginKey(request)) {
            return RequestLane.PUBLIC;
        }
        if (!RequestUtil.isFromLocalPlugin(request)) {
            pluginNetworks.remember(request.getRemoteAddr());
        }
        return pluginLane(route);
    }

    static boolean isRead(HttpServletRequest request) {
        return READS.contains(request.getMethod());
    }

    private static RequestLane pluginLane(ClassifiedRoute route) {
        return RESTMappingV3.MINECRAFT_LOGIN_ROUTES.contains(route.path()) ? RequestLane.LOGIN : RequestLane.PLUGIN;
    }
}
