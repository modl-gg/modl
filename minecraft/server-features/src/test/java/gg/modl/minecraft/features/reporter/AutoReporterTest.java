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
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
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
    private static final long COOLDOWN_MS = TimeUnit.SECONDS.toMillis(60);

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
        ViolationTracker violationTracker = new ViolationTracker(System::currentTimeMillis);
        StringBuilder serverName = new StringBuilder();
        for (int i = 0; i < 100; i++) serverName.append('s');
        AutoReporter autoReporter = new AutoReporter(PluginLogger.fromJul(Logger.getLogger("test")), config, ticketCreator,
                violationTracker, serverName::toString, () -> ANTICHEAT_NAME, System::currentTimeMillis);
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
                ViolationTracker violationTracker = new ViolationTracker(System::currentTimeMillis);
                AutoReporter autoReporter = new AutoReporter(PluginLogger.fromJul(Logger.getLogger("test")), config,
                        ticketCreator, violationTracker, config::getServerName, () -> ANTICHEAT_NAME, System::currentTimeMillis);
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
    void aFlagWhileTheTicketIsBeingCreatedFilesNothing() throws IOException {
        TestFixture fixture = createFixture();
        CompletableFuture<Void> creation = new CompletableFuture<>();
        fixture.ticketCreator.creation = creation;
        fixture.flag();

        fixture.flag();
        assertEquals(1, fixture.ticketCreator.tickets.size());

        creation.complete(null);
        assertTrue(fixture.violationTracker.getRecords(fixture.playerUuid).isEmpty());
        fixture.flag();
        assertEquals(1, fixture.ticketCreator.tickets.size());
    }

    @Test
    void aFailedTicketKeepsTheViolationsAndIsFiledAgainAfterTheDelay() throws IOException {
        TestFixture fixture = createFixture();
        fixture.ticketCreator.creation = failed();
        fixture.flag();
        assertEquals(1, fixture.ticketCreator.tickets.size());

        fixture.now += ReportState.FIRST_RETRY_DELAY_MS - 1;
        for (int flag = 0; flag < 10; flag++) fixture.flag();
        assertEquals(1, fixture.ticketCreator.tickets.size());
        assertEquals(11, fixture.violationTracker.getRecords(fixture.playerUuid).size());

        fixture.now += 1;
        fixture.ticketCreator.creation = CompletableFuture.completedFuture(null);
        fixture.flag();
        assertEquals(2, fixture.ticketCreator.tickets.size());
        assertTrue(fixture.ticketCreator.tickets.get(1).request.getSubject().contains("(VL: 12)"));
        assertTrue(fixture.violationTracker.getRecords(fixture.playerUuid).isEmpty());
    }

    @Test
    void theDelayAfterFailuresDoublesUpToTheCooldown() throws IOException {
        TestFixture fixture = createFixture();
        fixture.ticketCreator.creation = failed();
        fixture.flag();

        List<Long> delays = new ArrayList<>();
        for (int failure = 0; failure < 6; failure++) delays.add(fixture.millisUntilTheNextAttempt());

        assertEquals(Arrays.asList(5_000L, 10_000L, 20_000L, 40_000L, 60_000L, 60_000L), delays);
    }

    @Test
    void theFailuresOfOnePlayerOutlastTheReportsOfOthers() throws IOException {
        TestFixture fixture = createFixture();
        fixture.ticketCreator.creation = failed();
        fixture.flag();
        fixture.now += ReportState.FIRST_RETRY_DELAY_MS;

        fixture.flag(UUID.randomUUID());
        fixture.flag();

        assertEquals(10_000L, fixture.millisUntilTheNextAttempt());
    }

    @Test
    void theCooldownOutlastsARejoinAndThenEnds() throws IOException {
        TestFixture fixture = createFixture();
        fixture.flag();
        fixture.violationTracker.resetPlayer(fixture.playerUuid);

        fixture.now += COOLDOWN_MS - 1;
        fixture.flag();
        assertEquals(1, fixture.ticketCreator.tickets.size());

        fixture.now += 1;
        fixture.flag();
        assertEquals(2, fixture.ticketCreator.tickets.size());
    }

    @Test
    void aQuitWhileTheTicketIsBeingCreatedLeavesTheFailureHarmless() throws IOException {
        TestFixture fixture = createFixture();
        CompletableFuture<Void> creation = new CompletableFuture<>();
        fixture.ticketCreator.creation = creation;
        fixture.flag();
        fixture.violationTracker.resetPlayer(fixture.playerUuid);

        creation.completeExceptionally(new IOException("timeout"));

        assertTrue(fixture.violationTracker.getRecords(fixture.playerUuid).isEmpty());
        fixture.now += ReportState.FIRST_RETRY_DELAY_MS;
        fixture.flag();
        assertEquals(2, fixture.ticketCreator.tickets.size());
    }

    @Test
    void aThresholdAboveTheListedViolationsStillFilesAReport() throws IOException {
        TestFixture fixture = createFixture(ANTICHEAT_NAME, 300);

        for (int flag = 0; flag < 299; flag++) fixture.flag();
        assertTrue(fixture.ticketCreator.tickets.isEmpty());

        fixture.flag();
        assertEquals(1, fixture.ticketCreator.tickets.size());
        assertTrue(fixture.ticketCreator.tickets.get(0).request.getSubject().contains("(VL: 300)"));
    }

    private static CompletableFuture<Void> failed() {
        CompletableFuture<Void> failure = new CompletableFuture<>();
        failure.completeExceptionally(new IOException("the panel is down"));
        return failure;
    }

    private TestFixture createFixture() throws IOException {
        return createFixture(ANTICHEAT_NAME);
    }

    private TestFixture createFixture(String anticheatName) throws IOException {
        return createFixture(anticheatName, 1);
    }

    private TestFixture createFixture(String anticheatName, int threshold) throws IOException {
        return new TestFixture(loadConfig(threshold), anticheatName);
    }

    private ServerFeaturesConfig loadConfig() throws IOException {
        return loadConfig(1);
    }

    private ServerFeaturesConfig loadConfig(int threshold) throws IOException {
        Files.write(tempDir.resolve("server-features.yml"), String.join(System.lineSeparator(),
                "server-name: \"TestServer\"",
                "report-cooldown: 60",
                "report-violation-threshold:",
                "  default: " + threshold
        ).getBytes(StandardCharsets.UTF_8));
        return ServerFeaturesConfig.load(tempDir, PluginLogger.fromJul(Logger.getLogger("test")));
    }

    private static final class TestFixture {
        private long now = TimeUnit.DAYS.toMillis(1);
        private final UUID playerUuid = UUID.randomUUID();
        private final RecordingTicketCreator ticketCreator = new RecordingTicketCreator();
        private final ViolationTracker violationTracker = new ViolationTracker(() -> now);
        private final FakeReplayService replayService = new FakeReplayService();
        private final AutoReporter autoReporter;

        private TestFixture(ServerFeaturesConfig config, String anticheatName) {
            this.autoReporter = new AutoReporter(PluginLogger.fromJul(Logger.getLogger("test")), config, ticketCreator,
                    violationTracker, config::getServerName, () -> anticheatName, () -> now);
        }

        private void addViolation() {
            violationTracker.addViolation(playerUuid, SOURCE, CHECK_NAME, "verbose");
        }

        private void flag() {
            flag(playerUuid);
        }

        private void flag(UUID player) {
            violationTracker.addViolation(player, SOURCE, CHECK_NAME, "verbose");
            autoReporter.checkAndReport(player, PLAYER_NAME, SOURCE, CHECK_NAME);
        }

        private long millisUntilTheNextAttempt() {
            int attempts = ticketCreator.tickets.size();
            long since = now;
            while (ticketCreator.tickets.size() == attempts) {
                now += 1_000L;
                flag();
            }
            return now - since;
        }
    }

    private static final class RecordingTicketCreator implements TicketCreator {
        private final List<CreatedTicket> tickets = new ArrayList<>();
        private CompletableFuture<Void> creation = CompletableFuture.completedFuture(null);

        @Override
        public CompletableFuture<Void> createTicket(TicketRequest request) {
            tickets.add(new CreatedTicket(request));
            return creation;
        }
    }

    private static final class CountingTicketCreator implements TicketCreator {
        private final AtomicInteger tickets = new AtomicInteger();

        @Override
        public CompletableFuture<Void> createTicket(TicketRequest request) {
            tickets.incrementAndGet();
            return CompletableFuture.completedFuture(null);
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
