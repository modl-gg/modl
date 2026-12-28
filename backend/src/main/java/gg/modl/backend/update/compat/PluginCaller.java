package gg.modl.backend.update.compat;

import gg.modl.backend.infrastructure.rest.RequestUtil;
import gg.modl.backend.instance.MinecraftCredential;
import gg.modl.backend.network.NetworkRolePolicy;
import gg.modl.proto.modl.v1.ServerRole;
import gg.modl.update.CompatibilityHeaders;
import gg.modl.update.PluginUpdateReport;
import jakarta.servlet.http.HttpServletRequest;
import java.util.function.Supplier;
import org.jspecify.annotations.Nullable;

public final class PluginCaller {
    private final PluginIdentity identity;
    private final MinecraftCredential credential;
    private final Supplier<ServerRole> claimedRole;
    private final @Nullable String updateHeader;

    private PluginCaller(PluginIdentity identity, MinecraftCredential credential, Supplier<ServerRole> claimedRole,
                         @Nullable String updateHeader) {
        this.identity = identity;
        this.credential = credential;
        this.claimedRole = claimedRole;
        this.updateHeader = updateHeader;
    }

    public static PluginCaller connecting(PluginIdentity identity, MinecraftCredential credential, ServerRole claimedRole,
                                          @Nullable String updateHeader) {
        return new PluginCaller(identity, credential, () -> claimedRole, updateHeader);
    }

    public static PluginCaller requesting(PluginIdentity identity, HttpServletRequest request) {
        return new PluginCaller(identity, RequestUtil.requireMinecraftCredential(request), () -> StartupRole.claimedIn(request),
            request.getHeader(CompatibilityHeaders.PLUGIN_UPDATE));
    }

    public PluginIdentity identity() {
        return identity;
    }

    public MinecraftCredential credential() {
        return credential;
    }

    public ServerRole role() {
        return NetworkRolePolicy.roleOf(credential, claimedRole.get());
    }

    public @Nullable PluginUpdateReport update() {
        return PluginUpdateReport.fromHeader(updateHeader);
    }
}
