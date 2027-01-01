package gg.modl.minecraft.features.member;

import gg.modl.minecraft.api.http.request.StartupRequest;
import gg.modl.minecraft.core.boot.PlatformType;
import gg.modl.minecraft.core.boot.VersionMismatchReports;
import gg.modl.minecraft.core.connection.BackendClientIdentity;
import gg.modl.minecraft.core.connection.BackendConnections;
import gg.modl.minecraft.core.connection.BackendEndpoint;
import gg.modl.minecraft.core.connection.config.ConnectionConfig;
import gg.modl.minecraft.core.connection.config.ConnectionConfigException;
import gg.modl.minecraft.core.connection.config.ConnectionMode;
import gg.modl.minecraft.core.connection.config.RemoteSettings;
import gg.modl.minecraft.core.feature.FeatureSettings;
import gg.modl.minecraft.core.network.MemberActionSender;
import gg.modl.minecraft.core.selfupdate.SelfUpdate;
import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.minecraft.features.AbstractServerFeatures;
import gg.modl.minecraft.features.FakeFeatureScheduler;
import gg.modl.minecraft.features.FeaturePlayer;
import gg.modl.minecraft.features.FeaturePlayerProvider;
import gg.modl.minecraft.features.FeatureScheduler;
import gg.modl.minecraft.features.FeaturesPluginContext;
import gg.modl.minecraft.features.config.ServerFeaturesConfig;
import gg.modl.minecraft.features.config.StaffModeConfig;
import gg.modl.minecraft.features.link.CoreLink;
import gg.modl.minecraft.features.locale.FeaturesLocaleManager;
import gg.modl.minecraft.features.moderation.LocalModerationOps;
import gg.modl.minecraft.features.mute.MutedCommandGuard;
import gg.modl.minecraft.features.reporter.hook.AnticheatRegistry;
import gg.modl.update.plugin.PluginServerRole;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MemberModeTest {
    private static final PluginLogger LOGGER = PluginLogger.fromJul(Logger.getLogger("MemberModeTest"));

    @TempDir
    Path dataFolder;

    private final List<String> steps = new ArrayList<>();

    @Test
    void aMistakeInTheConfigurationIsNotTheFaultOfTheVersion() {
        assertTrue(MemberMode.failedToStart(new ConnectionConfigException("connection.yml: remote.url is missing")).isCausedByTheHost());
        assertFalse(MemberMode.failedToStart(new IllegalStateException("broken")).isCausedByTheHost());
    }

    @Test
    void theFeaturesStopWhileTheirUploadsAndTheConnectionStillWork() {
        RecordingFeatures features = new RecordingFeatures();
        features.uploadEvidenceTo(new BackendConnections(BackendEndpoint.of("http://127.0.0.1:9", "key"),
                BackendClientIdentity.newBoot(PlatformType.SPIGOT, PluginServerRole.MEMBER), new VersionMismatchReports(), SelfUpdate.NONE));
        MemberMode mode = new MemberMode(features, new RecordingLifecycle(), () -> steps.add("settings unbound"),
                () -> steps.add("hub link ended"), () -> {
                    steps.add("connection ended");
                    features.stopEvidenceUploads();
                }, LOGGER);

        mode.disable();

        assertEquals(Arrays.asList("uploads started", "settings unbound", "hub link ended", "lifecycle stopped",
                "features stopped", "connection ended", "uploads stopped"), steps);
    }

    @Test
    void everyStepRunsWhenEarlierOnesFail() {
        RecordingFeatures features = new RecordingFeatures();
        features.stopFailure = new IllegalStateException("recorder");
        MemberMode mode = new MemberMode(features, new RecordingLifecycle(), () -> { }, () -> {
            throw new IllegalStateException("hub link");
        }, () -> steps.add("connection ended"), LOGGER);

        mode.disable();

        assertEquals(Arrays.asList("lifecycle stopped", "features stopped", "connection ended"), steps);
    }

    @Test
    void aStartThatFailsStopsWhatItStartedAndReportsItsOwnFailure() {
        RecordingFeatures features = new RecordingFeatures();
        features.startFailure = new IllegalStateException("no staff mode");
        features.stopFailure = new IllegalStateException("recorder");

        IllegalStateException failure = assertThrows(IllegalStateException.class,
                () -> MemberMode.<RecordingFeatures>starting()
                        .features(features)
                        .platformType(PlatformType.SPIGOT)
                        .config(ConnectionConfig.builder().mode(ConnectionMode.BEHIND_PROXY).build())
                        .configPath("plugins/modl/connection.yml")
                        .selfUpdate(SelfUpdate.NONE)
                        .request(new StartupRequest("3.0.0", "SPIGOT", "1.21", 20))
                        .logger(LOGGER)
                        .debug(false)
                        .lifecycle(new RecordingLifecycle())
                        .reloadedRemoteSettings(() -> RemoteSettings.builder().build())
                        .apiKeyOnDisk(Optional::empty)
                        .enable());

        assertSame(features.startFailure, failure);
        assertEquals(Arrays.asList("lifecycle stopped", "features stopped"), steps);
    }

    private final class RecordingLifecycle implements FeaturesLifecycle<RecordingFeatures> {
        @Override
        public void started(RecordingFeatures features) {
            steps.add("lifecycle started");
        }

        @Override
        public void stopped() {
            steps.add("lifecycle stopped");
        }
    }

    private final class RecordingFeatures extends AbstractServerFeatures {
        private RuntimeException startFailure = new IllegalStateException("not started by this test");
        private RuntimeException stopFailure;

        private RecordingFeatures() {
            super(new Context(), ServerFeaturesConfig.packaged(), LOGGER,
                    new AnticheatRegistry(Collections.emptyList(), LOGGER));
        }

        @Override
        protected LocalModerationOps startModerationHandlers(FeaturesLocaleManager localeManager,
                                                             StaffModeConfig staffModeConfig, MemberActionSender actions,
                                                             Supplier<String> serverName, MutedCommandGuard mutedCommands) {
            throw startFailure;
        }

        @Override
        protected void uploadReplaysTo(BackendConnections connections) {
            steps.add("uploads started");
        }

        @Override
        protected void stopReplayUploads() {
            steps.add("uploads stopped");
        }

        @Override
        protected void onDisable() {
            steps.add("features stopped");
            if (stopFailure != null) throw stopFailure;
        }

        @Override
        protected void registerServerCommand(FeaturesLocaleManager localeManager) {
        }

        @Override
        protected void applyReplaySettings(FeatureSettings previous, FeatureSettings next) {
        }

        @Override
        protected boolean supportsReplays() {
            return false;
        }

        @Override
        protected long replayMemoryLimitBytes() {
            return 0L;
        }

        @Override
        protected void registerPlatformEvents() {
        }

        @Override
        protected void registerProxyCommand(CoreLink coreLink, FeaturesLocaleManager localeManager) {
        }
    }

    private static final class NobodyOnline implements FeaturePlayerProvider {
        @Override
        public Collection<FeaturePlayer> getOnlinePlayers() {
            return Collections.emptyList();
        }

        @Override
        public boolean isOnline(UUID uuid) {
            return false;
        }

        @Override
        public boolean dispatchConsoleCommand(String command) {
            return true;
        }
    }

    private final class Context implements FeaturesPluginContext {
        @Override
        public Path getDataFolder() {
            return dataFolder;
        }

        @Override
        public void saveDefaultResource(String resourcePath) {
        }

        @Override
        public FeatureScheduler getScheduler() {
            return FakeFeatureScheduler.inline();
        }

        @Override
        public FeaturePlayerProvider getPlayerProvider() {
            return new NobodyOnline();
        }

        @Override
        public String getMinecraftVersion() {
            return "test";
        }
    }
}
