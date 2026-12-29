package gg.modl.minecraft.core.selfupdate;

import gg.modl.minecraft.core.boot.StartupFailure;
import gg.modl.minecraft.core.connection.config.ConnectionConfig;
import gg.modl.minecraft.core.plugin.PluginInfo;
import gg.modl.update.plugin.PluginUpdateReport;
import gg.modl.update.plugin.PluginUpdateStatus;
import gg.modl.update.plugin.PluginUpdateTarget;
import gg.modl.update.version.ReleaseVersion;
import gg.modl.update.version.VersionCompatibility;

import java.util.Optional;

public interface SelfUpdate extends UpdateExchange {
    SelfUpdate NONE = new SelfUpdate() {
        @Override
        public Optional<StartupFailure> begin() {
            return Optional.empty();
        }

        @Override
        public void configure(ConnectionConfig config, HostedPanel panel) {
        }

        @Override
        public void connected() {
        }

        @Override
        public void refused(VersionCompatibility compatibility) {
        }

        @Override
        public void unreachable() {
        }

        @Override
        public void startFailed(StartupFailure failure) {
        }

        @Override
        public Optional<String> remedyFor(VersionCompatibility compatibility) {
            return Optional.empty();
        }

        @Override
        public String describe() {
            return SelfUpdateText.UP_TO_DATE;
        }

        @Override
        public void shutdown() {
        }

        @Override
        public PluginUpdateReport report() {
            return PluginUpdateReport.of(PluginUpdateStatus.CURRENT, ReleaseVersion.parse(PluginInfo.VERSION));
        }

        @Override
        public void answered(PluginUpdateTarget target) {
        }

        @Override
        public void pushed(PluginUpdateTarget target) {
        }

        @Override
        public void linkLost() {
        }

        @Override
        public Runnable onReportChanged(Runnable listener) {
            return () -> { };
        }
    };

    Optional<StartupFailure> begin();

    void configure(ConnectionConfig config, HostedPanel panel);

    void connected();

    void refused(VersionCompatibility compatibility);

    void unreachable();

    void startFailed(StartupFailure failure);

    Optional<String> remedyFor(VersionCompatibility compatibility);

    String describe();

    void shutdown();
}
