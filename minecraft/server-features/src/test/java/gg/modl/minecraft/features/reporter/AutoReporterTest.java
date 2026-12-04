package gg.modl.minecraft.features.reporter;

import gg.modl.minecraft.api.http.request.CreateTicketRequest;
import gg.modl.minecraft.api.http.request.TicketLimits;
import gg.modl.minecraft.core.feature.FeatureSettings;
import gg.modl.minecraft.core.impl.http.proto.TicketProtoMapper;
import gg.modl.minecraft.features.config.ServerFeaturesConfig;
import gg.modl.minecraft.features.reporter.detection.DetectionSource;
import gg.modl.minecraft.features.reporter.detection.ViolationTracker;
import gg.modl.minecraft.core.service.ReplayCaptureResult;
import gg.modl.minecraft.core.service.ReplayCaptureStatus;
import gg.modl.minecraft.core.service.ReplayRecordingOutcome;
import gg.modl.minecraft.core.service.ReplayRecordingResult;
import gg.modl.minecraft.core.service.ReplayService;
import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.proto.modl.v1.MinecraftCreateTicketRequest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AutoReporterTest {

    private static final DetectionSource SOURCE = DetectionSource.named("GrimAC");
    private static final String CHECK_NAME = "speed";
    private static final String PLAYER_NAME = "byteful";
    private static final String ANTICHEAT_NAME = "TestAC";

    @TempDir
    Path tempDir;

    @Test
    void successfulReplayCaptureCreatesTicketWithReplayId() throws IOException {
        TestFixture fixture = createFixture();
        CompletableFuture<ReplayCaptureResult> replayFuture = new CompletableFuture<>();
        fixture.replayService.status = ReplayCaptureStatus.OK;
        fixture.replayService.captureFuture = replayFuture;
        fixture.autoReporter.setReplayService(fixture.replayService);
        fixture.addViolation();

        fixture.autoReporter.checkAndReport(fixture.playerUuid, PLAYER_NAME, SOURCE, CHECK_NAME);
        replayFuture.complete(ReplayCaptureResult.ok("replay-123"));

        assertEquals(1, fixture.ticketCreator.tickets.size());
        assertEquals("replay-123", fixture.ticketCreator.tickets.get(0).replayUrl);
    }

    @Test
    void failedReplayCaptureStillCreatesTicketWithoutReplayId() throws IOException {
        TestFixture fixture = createFixture();
        CompletableFuture<ReplayCaptureResult> replayFuture = new CompletableFuture<>();
        fixture.replayService.status = ReplayCaptureStatus.OK;
        fixture.replayService.captureFuture = replayFuture;
        fixture.autoReporter.setReplayService(fixture.replayService);
        fixture.addViolation();

        fixture.autoReporter.checkAndReport(fixture.playerUuid, PLAYER_NAME, SOURCE, CHECK_NAME);
        replayFuture.completeExceptionally(new IOException("upload failed"));

        assertEquals(1, fixture.ticketCreator.tickets.size());
        assertNull(fixture.ticketCreator.tickets.get(0).replayUrl);
    }

    @Test
    void coldReplayStatusStillAttemptsCaptureBeforeCreatingTicket() throws IOException {
        TestFixture fixture = createFixture();
        CompletableFuture<ReplayCaptureResult> replayFuture = new CompletableFuture<>();
        fixture.replayService.status = ReplayCaptureStatus.NO_ACTIVE_RECORDING;
        fixture.replayService.captureFuture = replayFuture;
        fixture.autoReporter.setReplayService(fixture.replayService);
        fixture.addViolation();

        fixture.autoReporter.checkAndReport(fixture.playerUuid, PLAYER_NAME, SOURCE, CHECK_NAME);

        assertEquals(1, fixture.replayService.captureAttempts);
        assertEquals(0, fixture.ticketCreator.tickets.size());

        replayFuture.complete(ReplayCaptureResult.ok("replay-123"));

        assertEquals(1, fixture.ticketCreator.tickets.size());
        assertEquals("replay-123", fixture.ticketCreator.tickets.get(0).replayUrl);
    }

    @Test
    void pendingReplayCaptureSuppressesDuplicateTicketCreation() throws IOException {
        TestFixture fixture = createFixture();
        CompletableFuture<ReplayCaptureResult> replayFuture = new CompletableFuture<>();
        fixture.replayService.status = ReplayCaptureStatus.OK;
        fixture.replayService.captureFuture = replayFuture;
        fixture.autoReporter.setReplayService(fixture.replayService);
        fixture.addViolation();

        fixture.autoReporter.checkAndReport(fixture.playerUuid, PLAYER_NAME, SOURCE, CHECK_NAME);
        fixture.autoReporter.checkAndReport(fixture.playerUuid, PLAYER_NAME, SOURCE, CHECK_NAME);
        replayFuture.complete(ReplayCaptureResult.ok("replay-123"));

        assertEquals(1, fixture.ticketCreator.tickets.size());
        assertEquals("replay-123", fixture.ticketCreator.tickets.get(0).replayUrl);
    }

    @Test
    void cooldownAppliesAfterIntendedReportSubmission() throws IOException {
        TestFixture fixture = createFixture();
        fixture.addViolation();

        fixture.autoReporter.checkAndReport(fixture.playerUuid, PLAYER_NAME, SOURCE, CHECK_NAME);
        fixture.addViolation();
        fixture.autoReporter.checkAndReport(fixture.playerUuid, PLAYER_NAME, SOURCE, CHECK_NAME);

        assertEquals(1, fixture.ticketCreator.tickets.size());
    }

    @Test
    void anAutomatedReportNamesTheAnticheatAsItsSourceAndHasNoPlayerCreator() throws IOException {
        TestFixture fixture = createFixture();
        fixture.addViolation();

        fixture.autoReporter.checkAndReport(fixture.playerUuid, PLAYER_NAME, SOURCE, CHECK_NAME);

        TicketRequest report = fixture.ticketCreator.tickets.get(0).request;
        CreateTicketRequest request = report.toCreateTicketRequest();
        assertEquals(ANTICHEAT_NAME, request.getAutomatedSource());
        assertNull(request.getCreatorUuid());
        assertNull(request.getCreatorName());
        assertEquals(fixture.playerUuid.toString(), request.getReportedPlayerUuid());
        assertEquals(PLAYER_NAME, request.getReportedPlayerName());
    }

    @Test
    void anAutomatedReportWithTheDefaultAnticheatNameFitsTheTicketWireContract() throws IOException {
        TestFixture fixture = createFixture(FeatureSettings.NONE.getAnticheatName());
        fixture.addViolation();

        fixture.autoReporter.checkAndReport(fixture.playerUuid, PLAYER_NAME, SOURCE, CHECK_NAME);

        MinecraftCreateTicketRequest wire =
                TicketProtoMapper.toProto(fixture.ticketCreator.tickets.get(0).request.toCreateTicketRequest());
        assertEquals(FeatureSettings.NONE.getAnticheatName(), wire.getAutomatedSource());
        assertFalse(wire.hasCreatorUuid());
        assertEquals(new ArrayList<String>(), WireRules.violations(wire));
    }

    @Test
    void theWireRuleCheckRefusesTheAnticheatNameAsCreator() {
        MinecraftCreateTicketRequest wire = TicketProtoMapper.toProto(CreateTicketRequest.builder()
                .creatorUuid(UUID.randomUUID().toString())
                .creatorName(FeatureSettings.NONE.getAnticheatName())
                .type("player")
                .build());

        assertFalse(WireRules.violations(wire).isEmpty());
    }

    @Test
    void aFullViolationHistoryStaysWithinTheTicketLimitsAndKeepsTheNewestRecord() throws IOException {
        TestFixture fixture = createFixture();
        StringBuilder padding = new StringBuilder();
        for (int i = 0; i < 500; i++) padding.append('x');
        for (int i = 0; i < 200; i++) {
            fixture.violationTracker.addViolation(fixture.playerUuid, SOURCE, CHECK_NAME, "detail-" + i + "-" + padding);
        }

        fixture.autoReporter.checkAndReport(fixture.playerUuid, PLAYER_NAME, SOURCE, CHECK_NAME);

        TicketRequest report = fixture.ticketCreator.tickets.get(0).request;
        String description = report.getDescription();
        assertTrue(description.length() <= TicketLimits.DESCRIPTION);
        assertTrue(description.contains("detail-199-"));
        assertFalse(description.contains("detail-0-"));
        assertTrue(description.contains(" earlier)"));
        assertTrue(description.endsWith("\n```"));
        assertEquals(new ArrayList<String>(), WireRules.violations(TicketProtoMapper.toProto(report.toCreateTicketRequest())));
    }

    @Test
    void aLongCheckNameIsCutSoTheSubjectFits() throws IOException {
        TestFixture fixture = createFixture();
        StringBuilder checkName = new StringBuilder();
        for (int i = 0; i < 300; i++) checkName.append('c');
        fixture.violationTracker.addViolation(fixture.playerUuid, SOURCE, checkName.toString(), "verbose");

        fixture.autoReporter.checkAndReport(fixture.playerUuid, PLAYER_NAME, SOURCE, checkName.toString());

        TicketRequest report = fixture.ticketCreator.tickets.get(0).request;
        assertTrue(report.getSubject().length() <= TicketLimits.SUBJECT);
        assertTrue(report.getSubject().startsWith("[" + ANTICHEAT_NAME + "] "));
        assertTrue(report.getSubject().contains(PLAYER_NAME));
        assertEquals(new ArrayList<String>(), WireRules.violations(TicketProtoMapper.toProto(report.toCreateTicketRequest())));
    }

    @Test
    void aLongServerNameIsCutToTheCreatedServerLimit() throws IOException {
        ServerFeaturesConfig config = loadConfig();
        RecordingTicketCreator ticketCreator = new RecordingTicketCreator();
        ViolationTracker violationTracker = new ViolationTracker();
        StringBuilder serverName = new StringBuilder();
        for (int i = 0; i < 100; i++) serverName.append('s');
        AutoReporter autoReporter = new AutoReporter(PluginLogger.fromJul(Logger.getLogger("test")), config, ticketCreator,
                violationTracker, serverName::toString, () -> ANTICHEAT_NAME);
        UUID playerUuid = UUID.randomUUID();
        violationTracker.addViolation(playerUuid, SOURCE, CHECK_NAME, "verbose");

        autoReporter.checkAndReport(playerUuid, PLAYER_NAME, SOURCE, CHECK_NAME);

        CreateTicketRequest request = ticketCreator.tickets.get(0).request.toCreateTicketRequest();
        assertEquals(TicketLimits.CREATED_SERVER, request.getCreatedServer().length());
        assertEquals(new ArrayList<String>(), WireRules.violations(TicketProtoMapper.toProto(request)));
    }

    @Test
    void concurrentFlagsPastTheThresholdFileOneReport() throws Exception {
        ServerFeaturesConfig config = loadConfig();
        ExecutorService flaggers = Executors.newFixedThreadPool(2);
        try {
            for (int iteration = 0; iteration < 200; iteration++) {
                CountingTicketCreator ticketCreator = new CountingTicketCreator();
                ViolationTracker violationTracker = new ViolationTracker();
                AutoReporter autoReporter = new AutoReporter(PluginLogger.fromJul(Logger.getLogger("test")), config,
                        ticketCreator, violationTracker, config::getServerName, () -> ANTICHEAT_NAME);
                UUID playerUuid = UUID.randomUUID();
                violationTracker.addViolation(playerUuid, SOURCE, CHECK_NAME, "verbose");
                CountDownLatch start = new CountDownLatch(1);
                List<Future<Object>> flags = new ArrayList<>();
                for (int thread = 0; thread < 2; thread++) {
                    flags.add(flaggers.submit(() -> {
                        start.await();
                        autoReporter.checkAndReport(playerUuid, PLAYER_NAME, SOURCE, CHECK_NAME);
                        return null;
                    }));
                }

                start.countDown();
                for (Future<Object> flag : flags) flag.get(5, TimeUnit.SECONDS);

                assertEquals(1, ticketCreator.tickets.get(), "iteration " + iteration);
            }
        } finally {
            flaggers.shutdownNow();
        }
    }

    @Test
    void ticketCreationFailureIsLoggedWithoutSettingCooldown() throws IOException {
        ServerFeaturesConfig config = loadConfig();
        ThrowingTicketCreator ticketCreator = new ThrowingTicketCreator();
        ViolationTracker violationTracker = new ViolationTracker();
        Logger logger = isolatedLogger("ticket-failure-no-replay");
        CapturingHandler handler = attachWarningHandler(logger);
        try {
            AutoReporter autoReporter = new AutoReporter(PluginLogger.fromJul(logger), config, ticketCreator, violationTracker, config::getServerName,
                    () -> ANTICHEAT_NAME);
            UUID playerUuid = UUID.randomUUID();
            violationTracker.addViolation(playerUuid, SOURCE, CHECK_NAME, "verbose");

            autoReporter.checkAndReport(playerUuid, PLAYER_NAME, SOURCE, CHECK_NAME);
            assertEquals(1, ticketCreator.attempts);
            assertEquals(1, handler.warnings.size());
            assertTrue(handler.warnings.get(0).getMessage().contains("Ticket creation failed"));

            autoReporter.checkAndReport(playerUuid, PLAYER_NAME, SOURCE, CHECK_NAME);
            assertEquals(2, ticketCreator.attempts);
            assertEquals(2, handler.warnings.size());
        } finally {
            logger.removeHandler(handler);
        }
    }

    @Test
    void ticketCreationFailureInReplayHandlerIsLoggedWithoutSettingCooldown() throws IOException {
        ServerFeaturesConfig config = loadConfig();
        ThrowingTicketCreator ticketCreator = new ThrowingTicketCreator();
        ViolationTracker violationTracker = new ViolationTracker();
        Logger logger = isolatedLogger("ticket-failure-with-replay");
        CapturingHandler handler = attachWarningHandler(logger);
        try {
            AutoReporter autoReporter = new AutoReporter(PluginLogger.fromJul(logger), config, ticketCreator, violationTracker, config::getServerName,
                    () -> ANTICHEAT_NAME);
            FakeReplayService replayService = new FakeReplayService();
            replayService.status = ReplayCaptureStatus.OK;
            replayService.captureFuture = CompletableFuture.completedFuture(ReplayCaptureResult.ok("replay-xyz"));
            autoReporter.setReplayService(replayService);
            UUID playerUuid = UUID.randomUUID();
            violationTracker.addViolation(playerUuid, SOURCE, CHECK_NAME, "verbose");

            autoReporter.checkAndReport(playerUuid, PLAYER_NAME, SOURCE, CHECK_NAME);
            assertEquals(1, ticketCreator.attempts);
            assertEquals(1, handler.warnings.size());
            assertTrue(handler.warnings.get(0).getMessage().contains("Ticket creation failed"));

            autoReporter.checkAndReport(playerUuid, PLAYER_NAME, SOURCE, CHECK_NAME);
            assertEquals(2, ticketCreator.attempts);
            assertEquals(2, handler.warnings.size());
        } finally {
            logger.removeHandler(handler);
        }
    }

    private static Logger isolatedLogger(String name) {
        Logger logger = Logger.getLogger("AutoReporterTest." + name + "." + UUID.randomUUID());
        logger.setUseParentHandlers(false);
        return logger;
    }

    private static CapturingHandler attachWarningHandler(Logger logger) {
        CapturingHandler handler = new CapturingHandler();
        logger.addHandler(handler);
        return handler;
    }

    private static final class CapturingHandler extends Handler {
        private final List<LogRecord> warnings = new ArrayList<>();

        @Override
        public void publish(LogRecord record) {
            if (record.getLevel().intValue() >= Level.WARNING.intValue()) {
                warnings.add(record);
            }
        }

        @Override public void flush() {}
        @Override public void close() throws SecurityException {}
    }

    private TestFixture createFixture() throws IOException {
        return createFixture(ANTICHEAT_NAME);
    }

    private TestFixture createFixture(String anticheatName) throws IOException {
        ServerFeaturesConfig config = loadConfig();
        RecordingTicketCreator ticketCreator = new RecordingTicketCreator();
        ViolationTracker violationTracker = new ViolationTracker();
        AutoReporter autoReporter = new AutoReporter(
                PluginLogger.fromJul(Logger.getLogger("test")),
                config,
                ticketCreator,
                violationTracker,
                config::getServerName,
                () -> anticheatName
        );
        return new TestFixture(autoReporter, ticketCreator, violationTracker, new FakeReplayService());
    }

    private ServerFeaturesConfig loadConfig() throws IOException {
        Files.write(tempDir.resolve("server-features.yml"), String.join(System.lineSeparator(),
                "server-name: \"TestServer\"",
                "report-cooldown: 60",
                "report-violation-threshold:",
                "  default: 1"
        ).getBytes(StandardCharsets.UTF_8));
        return ServerFeaturesConfig.load(tempDir);
    }

    private static final class TestFixture {
        private final UUID playerUuid = UUID.randomUUID();
        private final AutoReporter autoReporter;
        private final RecordingTicketCreator ticketCreator;
        private final ViolationTracker violationTracker;
        private final FakeReplayService replayService;

        private TestFixture(AutoReporter autoReporter, RecordingTicketCreator ticketCreator,
                            ViolationTracker violationTracker, FakeReplayService replayService) {
            this.autoReporter = autoReporter;
            this.ticketCreator = ticketCreator;
            this.violationTracker = violationTracker;
            this.replayService = replayService;
        }

        private void addViolation() {
            violationTracker.addViolation(playerUuid, SOURCE, CHECK_NAME, "verbose");
        }
    }

    private static final class ThrowingTicketCreator implements TicketCreator {
        private int attempts;

        @Override
        public void createTicket(TicketRequest request) {
            attempts++;
            throw new RuntimeException("ticket creation failed");
        }
    }

    private static final class RecordingTicketCreator implements TicketCreator {
        private final List<CreatedTicket> tickets = new ArrayList<>();

        @Override
        public void createTicket(TicketRequest request) {
            tickets.add(new CreatedTicket(request));
        }
    }

    private static final class CountingTicketCreator implements TicketCreator {
        private final AtomicInteger tickets = new AtomicInteger();

        @Override
        public void createTicket(TicketRequest request) {
            tickets.incrementAndGet();
        }
    }

    private static final class CreatedTicket {
        private final TicketRequest request;
        private final String replayUrl;

        private CreatedTicket(TicketRequest request) {
            this.request = request;
            this.replayUrl = request.getReplayUrl();
        }
    }

    private static final class FakeReplayService implements ReplayService {
        private ReplayCaptureStatus status = ReplayCaptureStatus.NO_ACTIVE_RECORDING;
        private int captureAttempts;
        private CompletableFuture<ReplayCaptureResult> captureFuture =
                CompletableFuture.completedFuture(ReplayCaptureResult.noActiveRecording());

        @Override
        public CompletableFuture<ReplayCaptureResult> captureReplayResult(UUID targetUuid, String targetName) {
            captureAttempts++;
            return captureFuture;
        }

        @Override
        public ReplayCaptureStatus getReplayStatus(UUID playerUuid) {
            return status;
        }

        @Override
        public CompletableFuture<ReplayRecordingResult> startRecording(UUID targetUuid, String targetName) {
            return CompletableFuture.completedFuture(ReplayRecordingResult.of(ReplayRecordingOutcome.NOT_AVAILABLE));
        }

        @Override
        public CompletableFuture<ReplayRecordingResult> stopRecording(UUID targetUuid, String targetName) {
            return CompletableFuture.completedFuture(ReplayRecordingResult.of(ReplayRecordingOutcome.NOT_AVAILABLE));
        }

        @Override
        public CompletableFuture<ReplayRecordingResult> recordingStatus(UUID targetUuid, String targetName) {
            return CompletableFuture.completedFuture(ReplayRecordingResult.of(ReplayRecordingOutcome.NOT_AVAILABLE));
        }
    }
}
