package gg.modl.backend.update.compat;

import gg.modl.backend.infrastructure.rest.ApiVersion;
import gg.modl.backend.infrastructure.rest.ClassifiedRoute;
import gg.modl.backend.infrastructure.rest.RESTMappingV2;
import gg.modl.backend.infrastructure.rest.RouteGroups;
import gg.modl.update.version.CompatibilityHeaders;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

@Component
@RequiredArgsConstructor
public class PluginCompatibilityInterceptor implements HandlerInterceptor {
    private final PluginCompatibilityPolicy policy;
    private final PluginTargets targets;

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        ClassifiedRoute route = RouteGroups.classify(request);
        if (!route.isMinecraftApi()) {
            return true;
        }
        response.setHeader(CompatibilityHeaders.PLUGIN_TARGET, targets.current().toHeader());
        PluginIdentity identity = identityOf(route, request);
        if (identity != null && !route.path().equals(RESTMappingV2.MINECRAFT_COMPATIBILITY)) {
            policy.requireCompatible(PluginCaller.requesting(identity, request));
            response.setHeader(CompatibilityHeaders.SERVER_VERSION, policy.serverVersion());
        }
        return true;
    }

    @Nullable
    private static PluginIdentity identityOf(ClassifiedRoute route, HttpServletRequest request) {
        return route.apiVersion() == ApiVersion.V1 ? PluginIdentity.fromHeaders(request) : PluginIdentity.required(request);
    }
}
