package gg.modl.minecraft.features.reporter.hook;

import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.minecraft.features.config.ServerFeaturesConfig;
import gg.modl.minecraft.features.reporter.AutoReporter;
import gg.modl.minecraft.features.reporter.detection.DetectionSource;
import gg.modl.minecraft.features.reporter.detection.ViolationTracker;

import java.util.UUID;

public final class ReportingFlagSink implements AnticheatFlagSink {
    private final ViolationTracker violationTracker;
    private final AutoReporter autoReporter;
    private final ServerFeaturesConfig config;
    private final PluginLogger logger;

    public ReportingFlagSink(ViolationTracker violationTracker, AutoReporter autoReporter, ServerFeaturesConfig config,
                             PluginLogger logger) {
        this.violationTracker = violationTracker;
        this.autoReporter = autoReporter;
        this.config = config;
        this.logger = logger;
    }

    @Override
    public void flag(DetectionSource source, UUID player, String playerName, String check, String details) {
        try {
            if (config.isDebug()) {
                int count = violationTracker.getViolationCount(player, source, check) + 1;
                logger.info("[DEBUG] " + source + " flag: player=" + playerName + " check=" + check
                        + " currentVL=" + count + " threshold=" + config.getReportViolationThreshold(check)
                        + " details=" + details);
            }
            violationTracker.addViolation(player, source, check, details);
            autoReporter.checkAndReport(player, playerName, source, check);
        } catch (RuntimeException e) {
            logger.warning("Error processing " + source + " flag event: " + e.getMessage());
        }
    }

    @Override
    public void skipped(DetectionSource source, String check, String playerName) {
        if (!config.isDebug()) return;
        logger.info("[DEBUG] " + source + " flag skipped for check: " + check + " player: " + playerName);
    }
}
