package gg.modl.minecraft.core.boot;

import gg.modl.minecraft.core.embedded.EmbeddedServerException;
import gg.modl.minecraft.core.embedded.StartupProgress;
import gg.modl.minecraft.core.support.RecordingPluginLogger;
import gg.modl.update.state.AttemptClock;
import org.junit.jupiter.api.Test;

import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StartupWatchTest {
    private static final long SECONDS_PER_CLOCK_READ = 10;
    private static final long POLL_MILLIS = 1;
    private static final int MAX_CHECKS = 1000;
    private static final long BUDGET_SECONDS = 600;

    private final AtomicLong now = new AtomicLong();
    private final StartupProgress progress = new StartupProgress(() -> now.addAndGet(TimeUnit.SECONDS.toNanos(SECONDS_PER_CLOCK_READ)),
            () -> { });
    private final RecordingPluginLogger logger = new RecordingPluginLogger();
    private final AtomicBoolean updateInProgress = new AtomicBoolean();
    private final StartupWatch watch = new StartupWatch(progress, updateInProgress::get, logger,
            Paths.get("plugins/modl/server/logs/server.log"), POLL_MILLIS);

    @Test
    void aStartThatMakesNoProgressFailsAfterTheStallTimeoutAndSaysWhereTheDetailsAre() {
        StartupWatch.Watch<String> stalled = watch.begin(new CompletableFuture<>());

        checkUntilSettled(stalled);

        assertEquals("The built-in panel made no startup progress for 180 seconds. Details are in "
                + Paths.get("plugins/modl/server/logs/server.log") + ".", failureOf(stalled.result()).getMessage());
        assertEquals(Arrays.asList(
                "Waiting for the built-in panel to start (15s)...",
                "Waiting for the built-in panel to start (30s)...",
                "Waiting for the built-in panel to start (45s)...",
                "Waiting for the built-in panel to start (60s)...",
                "Waiting for the built-in panel to start (75s)...",
                "Waiting for the built-in panel to start (90s)...",
                "Waiting for the built-in panel to start (105s)...",
                "Waiting for the built-in panel to start (120s)...",
                "Waiting for the built-in panel to start (135s)...",
                "Waiting for the built-in panel to start (150s)...",
                "Waiting for the built-in panel to start (165s)..."
        ), logger.infos());
    }

    @Test
    void aStartThatKeepsMakingProgressWaitsFarLongerThanTheStallTimeoutWithoutWaitingNotices() {
        CompletableFuture<String> download = new CompletableFuture<>();
        StartupWatch.Watch<String> watched = watch.begin(download);

        for (int check = 0; check < 60; check++) {
            progress.advance();
            watched.check();
        }
        download.complete("started");

        assertEquals("started", watched.result().join());
        assertTrue(logger.infos().isEmpty(), logger.infos().toString());
        assertTrue(TimeUnit.NANOSECONDS.toSeconds(now.get()) > AttemptClock.EMBEDDED_IDLE_SECONDS * 2);
    }

    @Test
    void aSlowPanelThatKeepsReportingProgressNeverStallsAndStillPrintsTheWaitingNotices() {
        CompletableFuture<String> launch = new CompletableFuture<>();
        StartupWatch.Watch<String> watched = watch.begin(launch);

        for (int check = 0; check < 60; check++) {
            progress.report(0);
            watched.check();
        }
        launch.complete("started");

        assertEquals("started", watched.result().join());
        assertTrue(TimeUnit.NANOSECONDS.toSeconds(now.get()) > AttemptClock.EMBEDDED_IDLE_SECONDS * 2);
        assertTrue(logger.infos().contains("Waiting for the built-in panel to start (180s)..."), logger.infos().toString());
    }

    @Test
    void timeThatPassedBeforeAnyoneWaitedDoesNotCountAsAStall() {
        now.addAndGet(TimeUnit.SECONDS.toNanos(AttemptClock.EMBEDDED_IDLE_SECONDS * 5));
        CompletableFuture<String> launch = new CompletableFuture<>();
        StartupWatch.Watch<String> watched = watch.begin(launch);

        watched.check();
        watched.check();
        launch.complete("started");

        assertEquals("started", watched.result().join());
    }

    @Test
    void aReportedBudgetWidensTheStallWindowAndAnUpdateSaysHowToRecover() {
        StartupWatch.Watch<String> updating = watch.begin(new CompletableFuture<>());
        updateInProgress.set(true);
        progress.report(BUDGET_SECONDS);

        checkUntilSettled(updating);

        String failure = failureOf(updating.result()).getMessage();
        assertTrue(failure.contains(BUDGET_SECONDS + " seconds while it was updating"), failure);
        assertTrue(failure.contains("Restart the Minecraft server"), failure);
    }

    @Test
    void aBudgetBelowTheDefaultKeepsTheDefaultWindow() {
        StartupWatch.Watch<String> watched = watch.begin(new CompletableFuture<>());
        progress.report(1);

        checkUntilSettled(watched);

        assertTrue(failureOf(watched.result()).getMessage().contains("for 180 seconds"));
    }

    @Test
    void waitingForThePreviousStartIsNeverAStall() {
        CompletableFuture<String> launch = new CompletableFuture<>();
        StartupWatch.Watch<String> watched = watch.begin(launch);
        progress.waitingForPreviousStart(true);

        for (int check = 0; check < 60; check++) watched.check();
        assertFalse(watched.result().isDone());

        progress.waitingForPreviousStart(false);
        launch.complete("started");
        assertEquals("started", watched.result().join());
    }

    @Test
    void aFailedStartSurfacesItsOwnMessage() {
        CompletableFuture<String> failed = new CompletableFuture<>();
        failed.completeExceptionally(new EmbeddedServerException("Port 8080 is already in use."));

        assertEquals("Port 8080 is already in use.", failureOf(watch.begin(failed).result()).getMessage());
    }

    @Test
    void aCancelledStartIsReportedAsCancelled() {
        CompletableFuture<String> cancelled = new CompletableFuture<>();
        cancelled.cancel(false);

        EmbeddedServerException failure = failureOf(watch.begin(cancelled).result());

        assertTrue(failure.getMessage().contains("cancelled"), failure.getMessage());
    }

    @Test
    void theTickerReportsAStallWithoutAnyoneWaitingOnIt() throws Exception {
        CompletableFuture<String> watched = watch.watch(new CompletableFuture<>());

        ExecutionException stalled = assertThrows(ExecutionException.class, () -> watched.get(10, TimeUnit.SECONDS));

        assertInstanceOf(EmbeddedServerException.class, stalled.getCause());
        assertTrue(stalled.getCause().getMessage().contains("no startup progress"), stalled.getCause().getMessage());
    }

    @Test
    void aStallIsRecordedBeforeAnyoneLearnsOfItAndALateStartNoLongerCounts() {
        CompletableFuture<String> launch = new CompletableFuture<>();
        AtomicReference<StartupWatch.Watch<String>> stalled = new AtomicReference<>();
        List<Boolean> knownWhileRecording = new ArrayList<>();
        stalled.set(watch.begin(launch, reason -> {
            launch.complete("started");
            knownWhileRecording.add(stalled.get().result().isDone());
        }));

        checkUntilSettled(stalled.get());

        assertEquals(Collections.singletonList(false), knownWhileRecording);
        assertTrue(failureOf(stalled.get().result()).getMessage().contains("no startup progress"));
    }

    @Test
    void aSettledWatchStopsChecking() {
        CompletableFuture<String> launch = new CompletableFuture<>();
        StartupWatch.Watch<String> watched = watch.begin(launch);
        launch.complete("started");
        long clockBefore = now.get();

        watched.check();

        assertEquals(clockBefore, now.get());
        assertFalse(watched.result().isCompletedExceptionally());
    }

    private static void checkUntilSettled(StartupWatch.Watch<?> watched) {
        for (int check = 0; check < MAX_CHECKS && !watched.result().isDone(); check++) watched.check();
        assertTrue(watched.result().isDone());
    }

    private static EmbeddedServerException failureOf(CompletableFuture<?> result) {
        ExecutionException failure = assertThrows(ExecutionException.class, result::get);
        return assertInstanceOf(EmbeddedServerException.class, failure.getCause());
    }
}
