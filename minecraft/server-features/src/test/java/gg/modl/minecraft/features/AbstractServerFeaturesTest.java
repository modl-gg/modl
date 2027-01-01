package gg.modl.minecraft.features;

import gg.modl.evidence.budget.EvidenceKind;
import gg.modl.evidence.budget.EvidenceShare;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.network.MemberActionSender;
import gg.modl.minecraft.core.feature.FeatureSettings;
import gg.modl.minecraft.core.feature.ServerFeatureFacts;
import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.minecraft.core.voice.VoiceMuteRoster;
import gg.modl.minecraft.features.config.ServerFeaturesConfig;
import gg.modl.minecraft.features.config.StaffModeConfig;
import gg.modl.minecraft.features.link.CoreLink;
import gg.modl.minecraft.features.locale.FeaturesLocaleManager;
import gg.modl.minecraft.features.moderation.LocalModerationOps;
import gg.modl.minecraft.features.mute.MutedCommandGuard;
import gg.modl.minecraft.features.reporter.AutoReporter;
import gg.modl.minecraft.features.reporter.TicketCreator;
import gg.modl.minecraft.features.reporter.TicketRequest;
import gg.modl.minecraft.features.reporter.detection.DetectionSource;
import gg.modl.minecraft.features.reporter.hook.AnticheatAttachment;
import gg.modl.minecraft.features.reporter.hook.AnticheatFlagSink;
import gg.modl.minecraft.features.reporter.hook.AnticheatIntegration;
import gg.modl.minecraft.features.reporter.hook.AnticheatRegistry;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AbstractServerFeaturesTest {
    private static final String CHECK = "Speed";
    private static final PluginLogger LOGGER = PluginLogger.fromJul(Logger.getLogger("AbstractServerFeaturesTest"));

    @TempDir
    Path dataFolder;

    @Test
    void replaysAndVoiceShareOneEvidenceBudgetClampedToAQuarterOfTheHeap() {
        TestFeatures features = new TestFeatures(new TestContext(dataFolder), ServerFeaturesConfig.load(dataFolder, LOGGER));
        long heap = Runtime.getRuntime().maxMemory();

        EvidenceShare replay = features.evidenceBudget.share(EvidenceKind.REPLAY, heap);
        EvidenceShare voice = features.evidenceBudget.share(EvidenceKind.VOICE, heap);

        assertTrue(replay.limitBytes() + voice.limitBytes() <= heap / 4 + 1);
        assertTrue(features.evidenceBudget.grantedBytes() <= features.evidenceBudget.clampBytes());
        replay.request(0L);
        voice.request(0L);
    }

    @Test
    void quittingClearsTheViolationsAndKeepsTheReportCooldownOfThePlayer() throws IOException {
        Files.write(dataFolder.resolve("server-features.yml"), String.join(System.lineSeparator(),
                "report-cooldown: 60",
                "report-violation-threshold:",
                "  default: 1"
        ).getBytes(StandardCharsets.UTF_8));
        RecordingTicketCreator tickets = new RecordingTicketCreator();
        TestFeatures features = new TestFeatures(new TestContext(dataFolder), ServerFeaturesConfig.load(dataFolder, LOGGER));
        features.enableStandalone(tickets, (action, onResult) -> { }, () -> "test", new LocaleManager(), new VoiceMuteRoster(failure -> { }), Optional::empty, () -> null);
        UUID player = UUID.randomUUID();

        features.flag(player);
        features.flag(player);
        assertEquals(1, tickets.requests.size());
        assertEquals(1, features.violationTracker.getRecords(player).size());

        features.playerLeft(player);
        assertTrue(features.violationTracker.getRecords(player).isEmpty());

        features.flag(player);
        assertEquals(1, tickets.requests.size());
        features.disable();
    }

    @Test
    void panelSettingsReachTheRecorderAndTheAnticheatHooksAndReportTheStatus() throws IOException {
        TestFeatures features = new TestFeatures(new TestContext(dataFolder), ServerFeaturesConfig.load(dataFolder, LOGGER));
        features.enableStandalone(new RecordingTicketCreator(), (action, onResult) -> { }, () -> "test", new LocaleManager(), new VoiceMuteRoster(failure -> { }), Optional::empty, () -> null);
        List<Boolean> reportedHooks = new ArrayList<>();
        features.reportStatusTo(() -> reportedHooks.add(serverFeatures(features).isAnticheatIntegrationActive()));
        FeatureSettings enabled = new FeatureSettings(true, true, true, true, 90, 48, 128, "Grim");

        assertEquals(0, features.grim.attaches);
        features.applyFeatureSettings(enabled);
        features.applyFeatureSettings(enabled);

        assertEquals(1, features.grim.attaches);
        assertEquals(Collections.singletonList(enabled), features.appliedReplaySettings.subList(1, 2));
        assertEquals(Collections.singletonList(true), reportedHooks);
        assertEquals(Collections.singletonList("GrimAC"), serverFeatures(features).getDetectedAnticheats());

        features.applyFeatureSettings(FeatureSettings.NONE);
        assertFalse(serverFeatures(features).isAnticheatIntegrationActive());
        assertEquals(FeatureSettings.NONE, features.appliedReplaySettings.get(features.appliedReplaySettings.size() - 1));
        features.disable();
    }

    @Test
    void aFeatureThatFailsDoesNotKeepTheNewSettingsFromTheOthers() throws IOException {
        ThrowableRecordingLogger logger = new ThrowableRecordingLogger();
        TestFeatures features = new TestFeatures(new TestContext(dataFolder), ServerFeaturesConfig.load(dataFolder, LOGGER), logger);
        features.enableStandalone(new RecordingTicketCreator(), (action, onResult) -> { }, () -> "test", new LocaleManager(), new VoiceMuteRoster(failure -> { }), Optional::empty, () -> null);
        List<ServerFeatureFacts> reported = new ArrayList<>();
        features.reportStatusTo(() -> reported.add(serverFeatures(features)));
        FeatureSettings enabled = new FeatureSettings(true, true, true, true, 90, 48, 128, "Grim");
        features.grim.nextFailure = new NoClassDefFoundError("ac/grim/grimac/api/GrimAbstractAPI");

        features.applyFeatureSettings(enabled);

        assertEquals(enabled, features.appliedReplaySettings.get(features.appliedReplaySettings.size() - 1));
        assertEquals(1, reported.size());
        assertEquals(Collections.singletonList("[server-features] Could not apply the panel settings to the anticheat-hooks feature"),
                logger.warningsWithThrowable);
        features.disable();
    }

    @Test
    void reloadReadsTheFilesOffTheMainThreadAndAppliesThemAndTheAnticheatHooksOnIt() throws IOException {
        writeReportCooldown(60);
        FakeFeatureScheduler scheduler = FakeFeatureScheduler.queued();
        TestFeatures features = new TestFeatures(new TestContext(dataFolder, scheduler), ServerFeaturesConfig.load(dataFolder, LOGGER));
        features.enableStandalone(new RecordingTicketCreator(), (action, onResult) -> { }, () -> "test", new LocaleManager(), new VoiceMuteRoster(failure -> { }), Optional::empty, () -> null);
        features.applyFeatureSettings(new FeatureSettings(true, true, true, true, 90, 48, 128, "Grim"));
        scheduler.runMainThreadTasks();
        assertEquals(1, features.grim.attaches);
        List<FeaturesReloadResult> results = new ArrayList<>();

        writeReportCooldown(30);
        features.reload(results::add);

        assertEquals(1, scheduler.asyncTasks());
        assertEquals(0, scheduler.mainThreadTasks());
        assertEquals(60, features.getFeaturesConfig().getReportCooldown());

        scheduler.runAsyncTasks();
        writeReportCooldown(15);

        assertEquals(60, features.getFeaturesConfig().getReportCooldown());
        assertEquals(1, features.grim.attaches);
        assertTrue(results.isEmpty());

        scheduler.runMainThreadTasks();

        assertEquals(30, features.getFeaturesConfig().getReportCooldown());
        assertEquals(2, features.grim.attaches);
        assertEquals(1, results.size());
        assertTrue(results.get(0).isSuccessful());
        features.disable();
    }

    @Test
    void aReloadThatFinishesAfterTheFeaturesStoppedReportsNothing() throws IOException {
        FakeFeatureScheduler scheduler = FakeFeatureScheduler.queued();
        TestFeatures features = new TestFeatures(new TestContext(dataFolder, scheduler), ServerFeaturesConfig.load(dataFolder, LOGGER));
        features.enableStandalone(new RecordingTicketCreator(), (action, onResult) -> { }, () -> "test", new LocaleManager(), new VoiceMuteRoster(failure -> { }), Optional::empty, () -> null);
        List<FeaturesReloadResult> results = new ArrayList<>();

        features.reload(results::add);
        scheduler.runAsyncTasks();
        features.disable();
        scheduler.runMainThreadTasks();

        assertTrue(results.isEmpty());
    }

    @Test
    void aPlatformThatFailsToStopStillLeavesNothingRunning() {
        ThrowableRecordingLogger logger = new ThrowableRecordingLogger();
        FakeFeatureScheduler scheduler = FakeFeatureScheduler.inline();
        TestFeatures features = new TestFeatures(new TestContext(dataFolder, scheduler), ServerFeaturesConfig.load(dataFolder, LOGGER), logger);
        features.enableStandalone(new RecordingTicketCreator(), (action, onResult) -> { }, () -> "test", new LocaleManager(), new VoiceMuteRoster(failure -> { }), Optional::empty, () -> null);
        features.applyFeatureSettings(new FeatureSettings(true, true, true, true, 90, 48, 128, "Grim"));
        assertEquals(1, features.grim.attaches);
        assertEquals(1, scheduler.timers());
        features.disableFailure = new IllegalStateException("the server refused");

        features.disable();

        assertEquals(1, features.grim.detaches);
        assertEquals(0, scheduler.timers());
        assertEquals(Collections.singletonList("Could not stop the server features of this platform while shutting down modl"),
                logger.warningsWithThrowable);
    }

    @Test
    void aReloadedFileWithBrokenYamlIsReportedByLocationWithoutAStackTrace() throws IOException {
        writeReportCooldown(60);
        ThrowableRecordingLogger logger = new ThrowableRecordingLogger();
        TestFeatures features = new TestFeatures(new TestContext(dataFolder), ServerFeaturesConfig.load(dataFolder, LOGGER), logger);
        features.enableStandalone(new RecordingTicketCreator(), (action, onResult) -> { }, () -> "test", new LocaleManager(), new VoiceMuteRoster(failure -> { }), Optional::empty, () -> null);
        writeLines("server-features.yml", "report-cooldown: 30", "debug: [oops");
        List<FeaturesReloadResult> results = new ArrayList<>();

        features.reload(results::add);

        assertEquals(Collections.singletonList("server-features.yml"), results.get(0).getFailures());
        assertEquals(60, features.getFeaturesConfig().getReportCooldown());
        assertTrue(logger.warningsWithThrowable.isEmpty());
        assertTrue(logger.warnings.stream().anyMatch(warning -> warning.matches(
                "\\[server-features] Failed to reload server-features\\.yml: not valid YAML at line \\d+, column \\d+ \\(.+\\)")),
                String.valueOf(logger.warnings));
        features.disable();
    }

    @Test
    void aReloadedStaffModeFileWithAWrongShapeIsReportedWithoutAStackTrace() throws IOException {
        ThrowableRecordingLogger logger = new ThrowableRecordingLogger();
        TestFeatures features = new TestFeatures(new TestContext(dataFolder), ServerFeaturesConfig.load(dataFolder, LOGGER), logger);
        features.enableStandalone(new RecordingTicketCreator(), (action, onResult) -> { }, () -> "test", new LocaleManager(), new VoiceMuteRoster(failure -> { }), Optional::empty, () -> null);
        writeLines("staff_mode.yml", "target_hotbar:", "  - \"minecraft:book\"");
        List<FeaturesReloadResult> results = new ArrayList<>();

        features.reload(results::add);

        assertEquals(Collections.singletonList("staff_mode.yml"), results.get(0).getFailures());
        assertTrue(logger.warningsWithThrowable.isEmpty());
        assertTrue(logger.warnings.contains("[server-features] Failed to reload staff_mode.yml: target_hotbar must be a section"),
                String.valueOf(logger.warnings));
        features.disable();
    }

    private void writeLines(String fileName, String... lines) throws IOException {
        Files.write(dataFolder.resolve(fileName), String.join(System.lineSeparator(), lines).getBytes(StandardCharsets.UTF_8));
    }

    private void writeReportCooldown(int seconds) throws IOException {
        Files.write(dataFolder.resolve("server-features.yml"),
                ("report-cooldown: " + seconds).getBytes(StandardCharsets.UTF_8));
    }

    private static ServerFeatureFacts serverFeatures(AbstractServerFeatures features) {
        return Objects.requireNonNull(features.featureStatus().getServerFeatures());
    }

    private static final class TestFeatures extends AbstractServerFeatures {
        private final List<FeatureSettings> appliedReplaySettings = new ArrayList<>();
        private final CountingIntegration grim;
        private RuntimeException disableFailure;

        private TestFeatures(FeaturesPluginContext context, ServerFeaturesConfig config) {
            this(context, config, new CountingIntegration());
        }

        private TestFeatures(FeaturesPluginContext context, ServerFeaturesConfig config, PluginLogger logger) {
            this(context, config, new CountingIntegration(), logger);
        }

        private TestFeatures(FeaturesPluginContext context, ServerFeaturesConfig config, CountingIntegration grim) {
            this(context, config, grim, LOGGER);
        }

        private TestFeatures(FeaturesPluginContext context, ServerFeaturesConfig config, CountingIntegration grim,
                             PluginLogger logger) {
            super(context, config, logger,
                    new AnticheatRegistry(Collections.<AnticheatIntegration>singletonList(grim), logger));
            this.grim = grim;
        }

        private void flag(UUID player) {
            violationTracker.addViolation(player, DetectionSource.named("GrimAC"), CHECK, "verbose");
            AutoReporter reporter = startedAutoReporter();
            if (reporter == null) throw new AssertionError("the features are not running");
            reporter.checkAndReport(player, "Flagged", DetectionSource.named("GrimAC"), CHECK);
        }

        @Override
        protected void registerServerCommand(FeaturesLocaleManager localeManager) {
        }

        @Override
        protected LocalModerationOps startModerationHandlers(FeaturesLocaleManager localeManager,
                                                             StaffModeConfig staffModeConfig,
                                                             MemberActionSender actions, Supplier<String> serverName,
                                                             MutedCommandGuard mutedCommands) {
            return new NoModeration();
        }

        @Override
        protected void applyReplaySettings(FeatureSettings previous, FeatureSettings next) {
            appliedReplaySettings.add(next);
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

        @Override
        protected void onDisable() {
            if (disableFailure != null) throw disableFailure;
        }
    }

    private static final class ThrowableRecordingLogger implements PluginLogger {
        private final List<String> warnings = new ArrayList<>();
        private final List<String> warningsWithThrowable = new ArrayList<>();

        @Override
        public void info(String message) {
        }

        @Override
        public void warning(String message) {
            warnings.add(message);
        }

        @Override
        public void warning(String message, Throwable throwable) {
            warningsWithThrowable.add(message);
        }

        @Override
        public void severe(String message) {
        }
    }

    private static final class CountingIntegration implements AnticheatIntegration {
        private int attaches;
        private int detaches;
        private NoClassDefFoundError nextFailure;

        @Override
        public String name() {
            NoClassDefFoundError failure = nextFailure;
            nextFailure = null;
            if (failure != null) throw failure;
            return "GrimAC";
        }

        @Override
        public boolean installed() {
            return true;
        }

        @Override
        public AnticheatAttachment attach(AnticheatFlagSink sink) {
            attaches++;
            return () -> detaches++;
        }
    }

    private static final class RecordingTicketCreator implements TicketCreator {
        private final List<TicketRequest> requests = new ArrayList<>();

        @Override
        public CompletableFuture<Void> createTicket(TicketRequest request) {
            requests.add(request);
            return CompletableFuture.completedFuture(null);
        }
    }

    private static final class TestContext implements FeaturesPluginContext {
        private final Path dataFolder;
        private final FeatureScheduler scheduler;

        private TestContext(Path dataFolder) {
            this(dataFolder, FakeFeatureScheduler.inline());
        }

        private TestContext(Path dataFolder, FeatureScheduler scheduler) {
            this.dataFolder = dataFolder;
            this.scheduler = scheduler;
        }

        @Override
        public Path getDataFolder() {
            return dataFolder;
        }

        @Override
        public void saveDefaultResource(String resourcePath) {
            try (InputStream input = getClass().getClassLoader().getResourceAsStream(resourcePath)) {
                if (input != null) Files.copy(input, dataFolder.resolve(resourcePath));
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
        }

        @Override
        public FeatureScheduler getScheduler() {
            return scheduler;
        }

        @Override
        public FeaturePlayerProvider getPlayerProvider() {
            return new NoPlayers();
        }

        @Override
        public String getMinecraftVersion() {
            return "test";
        }
    }

    private static final class NoPlayers implements FeaturePlayerProvider {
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

    private static final class NoModeration implements LocalModerationOps {
        @Override
        public Set<UUID> moderatedPlayers() {
            return Collections.emptySet();
        }

        @Override
        public boolean isFrozen(UUID uuid) {
            return false;
        }

        @Override
        public void freeze(UUID target) {
        }

        @Override
        public void unfreeze(UUID target) {
        }

        @Override
        public boolean isInStaffMode(UUID uuid) {
            return false;
        }

        @Override
        public boolean hasUnreportedRefusal(UUID uuid) {
            return false;
        }

        @Override
        public void enterStaffMode(UUID uuid) {
        }

        @Override
        public void exitStaffMode(UUID uuid) {
        }

        @Override
        public boolean isVanished(UUID uuid) {
            return false;
        }

        @Override
        public void applyVanish(UUID uuid, boolean vanished) {
        }

        @Override
        public void expectVanishedOnArrival(Set<UUID> players) {
        }

        @Override
        public void hideVanishedDeaths(boolean hidden) {
        }

        @Override
        public UUID targetOf(UUID staff) {
            return null;
        }

        @Override
        public void setTarget(UUID staff, UUID target) {
        }

        @Override
        public void clearTarget(UUID staff) {
        }

        @Override
        public boolean isTargeted(UUID player) {
            return false;
        }

        @Override
        public void listenToTargets(Consumer<UUID> targetChanged) {
        }
    }
}
