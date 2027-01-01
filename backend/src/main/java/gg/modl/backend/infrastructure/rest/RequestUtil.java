package gg.modl.backend.infrastructure.rest;

import gg.modl.backend.auth.session.AuthSessionData;
import gg.modl.backend.instance.MinecraftCredential;
import gg.modl.backend.server.data.Server;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.http.HttpServletRequest;
import org.jspecify.annotations.Nullable;
import java.util.Objects;

public final class RequestUtil {

    private RequestUtil() {
    }

    public static Server getRequestServer(HttpServletRequest request) {
        return Objects.requireNonNull((Server) request.getAttribute(RequestAttribute.SERVER), "Server should not be null if being called from panel route!");
    }

    @Nullable
    public static String getSessionEmail(HttpServletRequest request) {
        AuthSessionData session = getSession(request);
        return session != null ? session.getEmail() : null;
    }

    @Nullable
    public static AuthSessionData getSession(HttpServletRequest request) {
        return (AuthSessionData) request.getAttribute(RequestAttribute.SESSION);
    }

    @Nullable
    public static AuthSessionData getPendingSecondFactorSession(HttpServletRequest request) {
        return (AuthSessionData) request.getAttribute(RequestAttribute.PENDING_SECOND_FACTOR_SESSION);
    }

    public static AuthSessionData requireSession(HttpServletRequest request) {
        return Objects.requireNonNull(getSession(request), "An authenticated panel session is required for this route");
    }

    public static String requireSessionEmail(HttpServletRequest request) {
        return requireSession(request).getEmail();
    }

    public static MinecraftCredential requireMinecraftCredential(HttpServletRequest request) {
        if (request.getAttribute(RequestAttribute.MINECRAFT_CREDENTIAL) instanceof MinecraftCredential presented) {
            return presented;
        }
        throw new IllegalStateException("No Minecraft credential was authenticated for " + request.getRequestURI());
    }

    public static boolean isFromLocalPlugin(ServletRequest request) {
        return request.getAttribute(RequestAttribute.LOCAL_PLUGIN) != null;
    }
}
