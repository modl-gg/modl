package gg.modl.backend.infrastructure.web;

import gg.modl.backend.infrastructure.rest.RequestUtil;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Component;

@Component
public class ClientIpResolver {
    private static final String LOCAL_PLUGIN = "local plugin";

    public String resolve(HttpServletRequest request) {
        return request.getRemoteAddr();
    }

    public String resolveNetwork(HttpServletRequest request) {
        return RequestUtil.isFromLocalPlugin(request) ? LOCAL_PLUGIN : ClientNetworks.keyOf(resolve(request));
    }
}
