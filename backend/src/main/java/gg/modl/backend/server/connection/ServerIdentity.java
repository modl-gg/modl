package gg.modl.backend.server.connection;

import gg.modl.backend.infrastructure.rest.RequestUtil;
import gg.modl.backend.instance.MinecraftCredential;
import gg.modl.backend.update.compat.PluginIdentity;
import jakarta.servlet.http.HttpServletRequest;
import org.jspecify.annotations.Nullable;

public record ServerIdentity(MinecraftCredential credential, @Nullable String bootId) {
    public static ServerIdentity of(HttpServletRequest request) {
        PluginIdentity plugin = PluginIdentity.fromHeaders(request);
        return new ServerIdentity(RequestUtil.requireMinecraftCredential(request), plugin == null ? null : plugin.bootId());
    }

    ServerIdentity continuing(ServerIdentity earlier) {
        return bootId != null ? this : new ServerIdentity(credential, earlier.bootId);
    }

    boolean isBoot(MinecraftCredential otherCredential, String otherBootId) {
        return otherBootId.equals(bootId) && credential.isSameKeyAs(otherCredential);
    }
}
