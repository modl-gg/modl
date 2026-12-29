package gg.modl.minecraft.core.selfupdate;

import gg.modl.minecraft.api.http.response.StartupResponse;
import gg.modl.minecraft.core.plugin.PluginInfo;
import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.update.version.ReleaseVersion;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Pattern;

public final class UpdateNotice {
    private static final Pattern RELEASE_PAGE = Pattern.compile("https?://[\\x21-\\x7e]{1,500}");

    private final PluginLogger logger;
    private final String ownVersion;
    private final AtomicBoolean announced = new AtomicBoolean();

    public UpdateNotice(PluginLogger logger) {
        this(logger, PluginInfo.VERSION);
    }

    UpdateNotice(PluginLogger logger, String ownVersion) {
        this.logger = logger;
        this.ownVersion = ownVersion;
    }

    public void announceOnce(StartupResponse startup, boolean enabled, boolean followsThePanel) {
        if (!enabled || startup == null) return;
        ReleaseVersion latest = ReleaseVersion.tryParse(startup.getLatestVersion());
        if (followsThePanel && latest != null && latest.toString().equals(startup.getModlVersion())) return;
        if (latest == null || !newerThanThisPlugin(latest) || !announced.compareAndSet(false, true)) return;
        logger.warning("modl " + latest + " is available (this plugin is " + ownVersion + ").");
        String page = startup.getLatestReleaseUrl();
        if (page != null && RELEASE_PAGE.matcher(page).matches()) logger.warning("Release notes: " + page);
    }

    private boolean newerThanThisPlugin(ReleaseVersion latest) {
        ReleaseVersion own = ReleaseVersion.tryParse(ownVersion);
        return own == null || latest.isNewerThan(own);
    }
}
