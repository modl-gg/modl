package gg.modl.backend.update.compat;

import gg.modl.backend.infrastructure.rest.RequestUtil;
import gg.modl.backend.instance.MinecraftCredential;
import gg.modl.proto.modl.v1.ServerRole;
import gg.modl.update.plugin.PluginServerRole;
import gg.modl.update.plugin.PluginUpdateReport;
import gg.modl.update.version.CompatibilityHeaders;
import jakarta.servlet.http.HttpServletRequest;
import org.jspecify.annotations.Nullable;

public final class PluginCaller {
    private final PluginIdentity identity;
    private final MinecraftCredential credential;
    private final ServerRole claimedRole;
    private final @Nullable String updateHeader;

    private PluginCaller(PluginIdentity identity, MinecraftCredential credential, ServerRole claimedRole,
                         @Nullable String updateHeader) {
        this.identity = identity;
        this.credential = credential;
        this.claimedRole = claimedRole;
        this.updateHeader = updateHeader;
    }

    public static PluginCaller connecting(PluginIdentity identity, MinecraftCredential credential, ServerRole claimedRole,
                                          @Nullable String updateHeader) {
        return new PluginCaller(identity, credential, claimedRole, updateHeader);
    }

    public static PluginCaller requesting(PluginIdentity identity, HttpServletRequest request) {
        return new PluginCaller(identity, RequestUtil.requireMinecraftCredential(request), claimedIn(request),
            request.getHeader(CompatibilityHeaders.PLUGIN_UPDATE));
    }

    public PluginIdentity identity() {
        return identity;
    }

    public MinecraftCredential credential() {
        return credential;
    }

    public ServerRole role() {
        return credential.roleClaimedAs(claimedRole);
    }

    public @Nullable PluginUpdateReport update() {
        return PluginUpdateReport.fromHeader(updateHeader);
    }

    private static ServerRole claimedIn(HttpServletRequest request) {
        PluginServerRole role = PluginServerRole.fromHeader(request.getHeader(CompatibilityHeaders.SERVER_ROLE));
        return switch (role) {
            case CORE -> ServerRole.SERVER_ROLE_CORE;
            case MEMBER -> ServerRole.SERVER_ROLE_MEMBER;
            case null -> ServerRole.SERVER_ROLE_UNSPECIFIED;
        };
    }
}
