package gg.modl.minecraft.features.config;

import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.minecraft.features.resource.FeaturesYamlResource;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Getter
@Builder(toBuilder = true, builderMethodName = "")
@AllArgsConstructor(access = AccessLevel.PACKAGE)
public class ServerFeaturesConfig {
    static final String DEFAULT_THRESHOLD_KEY = "default";

    private volatile boolean debug;
    private volatile List<String> statWipeCommands;
    private volatile String serverName;
    private volatile int reportCooldown;
    private volatile Map<String, Integer> reportViolationThresholds;

    public static ServerFeaturesConfig load(Path dataDir, PluginLogger logger) {
        Path file = dataDir.resolve(ServerFeaturesManagedConfigs.SERVER_FEATURES.getFileName());
        return ServerFeaturesValues.of(FeaturesYamlResource.loadMap(file), logger).read();
    }

    public static ServerFeaturesConfig packaged() {
        return ServerFeaturesValues.packaged().read();
    }

    public int getReportViolationThreshold(String checkName) {
        Map<String, Integer> thresholds = reportViolationThresholds;
        Integer checkSpecific = thresholds.get(checkName.toLowerCase(Locale.ROOT));
        if (checkSpecific != null) return checkSpecific;
        Integer shared = thresholds.get(DEFAULT_THRESHOLD_KEY);
        if (shared == null) throw new IllegalStateException("The violation thresholds have no " + DEFAULT_THRESHOLD_KEY);
        return shared;
    }

    public boolean hasServerName() {
        return !serverName.isEmpty();
    }

    public List<String> settingsNeedingRestart(ServerFeaturesConfig other) {
        List<String> changed = new ArrayList<>();
        if (!serverName.equals(other.serverName)) changed.add(ServerFeaturesValues.SERVER_NAME);
        return changed;
    }

    public void applyReloadableSettings(ServerFeaturesConfig other) {
        statWipeCommands = other.statWipeCommands;
        debug = other.debug;
        reportCooldown = other.reportCooldown;
        reportViolationThresholds = other.reportViolationThresholds;
    }
}
