package gg.modl.backend.update.compat;

import gg.modl.backend.infrastructure.logging.OperatorNotice;
import gg.modl.backend.update.ReleaseBuild;
import gg.modl.update.plugin.PluginUpdateReport;
import gg.modl.update.version.ReleaseVersion;
import gg.modl.update.version.VersionCompatibility;
import java.util.LinkedHashSet;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

@Component
public class PluginCompatibilityPolicy {
    static final int NOTICE_CAPACITY = 64;
    private static final ReleaseVersion FIRST_SELF_UPDATING = ReleaseVersion.parse("3.0.0");

    private final ReleaseBuild build;
    private final RefusedServers refusedServers;
    private final PluginReports reports;
    private final PluginTargets targets;
    private final OperatorNotice notice;
    private final Set<String> noticed = new LinkedHashSet<>();

    public PluginCompatibilityPolicy(ReleaseBuild build, RefusedServers refusedServers, PluginReports reports,
                                     PluginTargets targets, OperatorNotice notice) {
        this.build = build;
        this.refusedServers = refusedServers;
        this.reports = reports;
        this.targets = targets;
        this.notice = notice;
    }

    public VersionCompatibility compatibilityOf(String pluginVersion) {
        return VersionCompatibility.between(ReleaseVersion.tryParse(pluginVersion), build.version());
    }

    public void requireCompatible(PluginCaller caller) {
        VersionCompatibility compatibility = judge(caller);
        if (!compatibility.isCompatible()) {
            throw new VersionMismatchException(compatibility, build.versionText());
        }
    }

    public VersionCompatibility judge(PluginCaller caller) {
        PluginIdentity identity = caller.identity();
        VersionCompatibility compatibility = compatibilityOf(identity.pluginVersion());
        if (compatibility.isCompatible()) {
            refusedServers.accepted(caller);
            reports.heardFrom(caller);
            return compatibility;
        }
        refusedServers.refused(caller, compatibility);
        announceOnce(caller, compatibility);
        return compatibility;
    }

    public String serverVersion() {
        return build.versionText();
    }

    private void announceOnce(PluginCaller caller, VersionCompatibility compatibility) {
        PluginIdentity identity = caller.identity();
        String key = identity.pluginVersion() + "|" + identity.platform();
        synchronized (noticed) {
            if (noticed.contains(key) || noticed.size() >= NOTICE_CAPACITY) {
                return;
            }
            noticed.add(key);
        }
        notice.publish("Refused a {} server running modl {}: this modl server is {}. {}", identity.platform(),
            identity.pluginVersion(), build.versionText(), remedy(caller, compatibility));
    }

    private String remedy(PluginCaller caller, VersionCompatibility compatibility) {
        ReleaseVersion plugin = ReleaseVersion.tryParse(caller.identity().pluginVersion());
        ReleaseVersion target = targets.current().version();
        if (plugin != null && plugin.compatibleWith(target)) {
            return "It connects once this modl server runs " + target + " too.";
        }
        if (compatibility == VersionCompatibility.SERVER_OLDER && plugin != null) {
            return "Update this modl server to " + plugin.compatibleVersions() + ".";
        }
        return followsThisServer(plugin, caller.update()) ? "It downloads modl " + target + " by itself; restart it when it is ready."
            : "Update the plugin on that server to " + build.version().compatibleVersions() + ".";
    }

    private static boolean followsThisServer(@Nullable ReleaseVersion plugin, @Nullable PluginUpdateReport update) {
        return plugin != null && !plugin.isOlderThan(FIRST_SELF_UPDATING) && (update == null || !update.status().needsAttention());
    }
}
