package gg.modl.minecraft.features.reporter;

import gg.modl.minecraft.core.util.Futures;
import gg.modl.minecraft.features.config.ServerFeaturesConfig;
import gg.modl.minecraft.features.reporter.detection.DetectionSource;
import gg.modl.minecraft.features.reporter.detection.ViolationTracker;
import gg.modl.minecraft.core.service.ReplayService;
import gg.modl.minecraft.core.util.PluginLogger;
import lombok.RequiredArgsConstructor;
import lombok.Setter;
import org.jspecify.annotations.Nullable;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

@RequiredArgsConstructor
public class AutoReporter {
    private static final long MILLIS_PER_SECOND = 1000L;
    private static final String TICKET_TYPE = "player";
    private static final String TICKET_PRIORITY = "NORMAL";

    private final PluginLogger logger;
    private final ServerFeaturesConfig config;
    private final TicketCreator ticketCreator;
    private final ViolationTracker violationTracker;
    private final Supplier<String> serverName;
    private final Supplier<String> displayedAnticheatName;

    @Setter private volatile @Nullable ReplayService replayService;

    private final ConcurrentHashMap<UUID, ReportState> reportStates = new ConcurrentHashMap<>();

    public void checkAndReport(UUID uuid, String playerName, DetectionSource source, String checkName) {
        ReplayService replays = replayService;
        if (replays != null) replays.recordOnSuspicion(uuid);
        int vl = violationTracker.getViolationCount(uuid, source, checkName);
        int threshold = config.getReportViolationThreshold(checkName);

        if (config.isDebug()) {
            logger.info("[DEBUG] checkAndReport: player=" + playerName
                    + " source=" + source.name() + " check=" + checkName
                    + " vl=" + vl + " threshold=" + threshold);
        }

        if (vl < threshold) return;
        if (!tryStartReport(uuid, playerName)) return;

        submitReport(uuid, playerName, source, checkName, vl);
    }

    private boolean tryStartReport(UUID uuid, String playerName) {
        long now = System.currentTimeMillis();
        long cooldownMs = config.getReportCooldown() * MILLIS_PER_SECOND;
        AtomicReference<ReportState> observed = new AtomicReference<>(ReportState.IDLE);
        reportStates.compute(uuid, (ignored, state) -> {
            ReportState current = state == null ? ReportState.IDLE : state;
            observed.set(current);
            return current.admits(now, cooldownMs) ? current.started() : state;
        });
        ReportState seen = observed.get();
        if (seen.admits(now, cooldownMs)) return true;
        if (config.isDebug()) logBlockedReport(playerName, seen, now, cooldownMs);
        return false;
    }

    private void logBlockedReport(String playerName, ReportState state, long now, long cooldownMs) {
        if (state.isInFlight()) {
            logger.info("[DEBUG] Report blocked by pending submission for " + playerName);
            return;
        }
        long remainingSeconds = state.remainingCooldown(now, cooldownMs) / MILLIS_PER_SECOND;
        logger.info("[DEBUG] Report blocked by cooldown for " + playerName
                + " (" + remainingSeconds + "s remaining)");
    }

    private void submitReport(UUID uuid, String playerName, DetectionSource source, String checkName, int vl) {
        String anticheatName = displayedAnticheatName.get();
        String uuidStr = uuid.toString();
        String subject = AutoReportText.subject(anticheatName, checkName, playerName, vl);
        String description = AutoReportText.description(playerName, source, checkName, vl,
                violationTracker.getRecords(uuid));

        logger.info("Auto-report triggered for " + playerName
                + " (" + source.name() + " " + checkName + " VL: " + vl + ")");

        ReplayService replays = replayService;
        if (replays == null || !replays.shouldAttemptCapture(uuid)) {
            finalizeTicket(uuid, uuidStr, anticheatName, subject, description, playerName, null);
            return;
        }

        CompletableFuture<@Nullable String> replayFuture;
        try {
            replayFuture = replays.captureReplay(uuid, playerName);
        } catch (RuntimeException e) {
            logger.warning("[anticheat] Replay capture failed for auto-report: " + playerName, e);
            finalizeTicket(uuid, uuidStr, anticheatName, subject, description, playerName, null);
            return;
        }

        Futures.whenComplete(replayFuture, (replayId, throwable) -> {
            String reportReplayId = replayId;
            if (throwable != null) {
                logger.warning("[anticheat] Replay capture failed for auto-report: " + playerName, throwable);
                reportReplayId = null;
            }
            if (replayId != null) {
                logger.info("[anticheat] Replay captured for auto-report: " + playerName + " -> " + replayId);
            }
            finalizeTicket(uuid, uuidStr, anticheatName, subject, description, playerName, reportReplayId);
        }, logger);
    }

    private void finalizeTicket(UUID uuid, String uuidStr, String anticheatName,
                                String subject, String description, String playerName, @Nullable String replayId) {
        boolean submitted = false;
        try {
            ticketCreator.createTicket(TicketRequest.builder()
                    .automatedSource(anticheatName)
                    .type(TICKET_TYPE)
                    .subject(subject)
                    .description(description)
                    .reportedPlayerUuid(uuidStr)
                    .reportedPlayerName(playerName)
                    .priority(TICKET_PRIORITY)
                    .createdServer(serverName.get())
                    .replayUrl(replayId)
                    .build());
            submitted = true;
        } catch (Exception e) {
            logger.warning("[anticheat] Ticket creation failed for auto-report: " + playerName, e);
        } finally {
            finishReport(uuid, submitted);
        }
    }

    private void finishReport(UUID uuid, boolean submitted) {
        if (submitted) violationTracker.resetPlayer(uuid);
        long now = System.currentTimeMillis();
        reportStates.computeIfPresent(uuid, (ignored, state) -> state.finished(submitted, now));
    }

    public void clearCooldown(UUID uuid) {
        reportStates.computeIfPresent(uuid, (ignored, state) -> state.withoutCooldown());
    }

    private static final class ReportState {
        private static final ReportState IDLE = new ReportState(false, null);

        private final boolean inFlight;
        private final @Nullable Long lastReportAt;

        private ReportState(boolean inFlight, @Nullable Long lastReportAt) {
            this.inFlight = inFlight;
            this.lastReportAt = lastReportAt;
        }

        boolean isInFlight() {
            return inFlight;
        }

        boolean admits(long now, long cooldownMs) {
            return !inFlight && remainingCooldown(now, cooldownMs) <= 0;
        }

        long remainingCooldown(long now, long cooldownMs) {
            Long reportedAt = lastReportAt;
            if (reportedAt == null) return 0;
            return Math.max(0, cooldownMs - (now - reportedAt));
        }

        ReportState started() {
            return new ReportState(true, lastReportAt);
        }

        @Nullable ReportState finished(boolean submitted, long now) {
            Long reportedAt = submitted ? Long.valueOf(now) : lastReportAt;
            return reportedAt == null ? null : new ReportState(false, reportedAt);
        }

        @Nullable ReportState withoutCooldown() {
            return inFlight ? new ReportState(true, null) : null;
        }
    }
}
