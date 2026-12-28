package gg.modl.backend.transcription.job;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import gg.modl.backend.ai.capability.UsageBudget;
import gg.modl.backend.infrastructure.scheduling.ScheduledDatabaseJobs;
import gg.modl.backend.support.ImmediateUnitOfWork;
import gg.modl.backend.transcription.TranscriptionFixtures;
import gg.modl.backend.transcription.provider.TranscriptionConnection;
import gg.modl.backend.transcription.settings.TranscriptionSettingsService;
import gg.modl.backend.transcription.usage.TranscriptionLane;
import gg.modl.backend.transcription.usage.TranscriptionUsage;
import java.net.URI;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class TranscriptionWorkerTest {
    private static final Instant NOW = Instant.parse("2026-06-15T14:00:00Z");
    private static final long WAIT_MS = 5_000;

    private final TranscriptionJobRepository jobs = mock(TranscriptionJobRepository.class);
    private final TranscriptionJobRunner runner = mock(TranscriptionJobRunner.class);
    private final TranscriptionSettingsService settings = mock(TranscriptionSettingsService.class);
    private final TranscriptionUsage usage = mock(TranscriptionUsage.class);
    private final TranscriptionWorker worker = new TranscriptionWorker(jobs, runner, settings, usage, mock(TranscriptionPauseNotice.class),
        mock(ScheduledDatabaseJobs.class), new ImmediateUnitOfWork(), Clock.fixed(NOW, ZoneOffset.UTC));

    @BeforeEach
    void ready() {
        TranscriptionConnection connection = new TranscriptionConnection(TranscriptionFixtures.CATALOG.find("speaches").orElseThrow(),
            URI.create("http://127.0.0.1:9/v1"), null, "whisper", List.of());
        when(settings.usable()).thenReturn(Optional.of(connection));
        when(usage.budget(any())).thenReturn(new UsageBudget(1, List.of()));
        when(jobs.claim(any(), any(), any())).thenReturn(true);
        when(jobs.retryLater(anyString(), anyInt(), anyBoolean(), anyString(), anyLong(), any(), any())).thenReturn(true);
    }

    @AfterEach
    void stop() {
        worker.destroy();
    }

    @Test
    void aQueuedJobIsClaimedAndRun() {
        when(jobs.findClaimable(TranscriptionLane.REPORT, NOW, 1)).thenReturn(List.of(job("report", 0)));

        worker.dispatch();

        verify(runner, timeout(WAIT_MS)).run(argThat(job -> "report".equals(job.id()) && job.attempts() == 1
            && job.status() == TranscriptionJobStatus.RUNNING));
    }

    @Test
    void aJobWithoutAttemptsLeftIsSettledByTheRunnerAndNeverClaimed() {
        TranscriptionJob spent = job("spent", TranscriptionJob.MAX_ATTEMPTS);
        when(jobs.findClaimable(TranscriptionLane.REPORT, NOW, 1)).thenReturn(List.of(spent));

        worker.dispatch();

        verify(runner).exhausted(spent);
        verify(jobs, never()).claim(any(), any(), any());
        verify(runner, never()).run(any());
    }

    @Test
    void aClaimedJobWaitsWithoutUsingAnAttemptWhenNoWorkerIsFree() throws InterruptedException {
        CountDownLatch release = new CountDownLatch(1);
        CountDownLatch busy = new CountDownLatch(TranscriptionWorker.MAX_THREADS);
        when(usage.budget(TranscriptionLane.REPORT)).thenReturn(new UsageBudget(TranscriptionWorker.MAX_THREADS, List.of()));
        when(jobs.findClaimable(TranscriptionLane.REPORT, NOW, TranscriptionWorker.MAX_THREADS)).thenReturn(IntStream
            .rangeClosed(0, TranscriptionWorker.MAX_THREADS).mapToObj(index -> job("report-" + index, 0)).toList());
        String waiting = "report-" + TranscriptionWorker.MAX_THREADS;
        doAnswer(call -> {
            busy.countDown();
            release.await();
            return null;
        }).when(runner).run(any());
        try {
            worker.dispatch();

            busy.await();
            verify(jobs).retryLater(eq(waiting), eq(1), eq(false), eq("BUSY"), eq(0L), eq(NOW), eq(NOW));
            verify(runner, never()).run(argThat(job -> waiting.equals(job.id())));
        } finally {
            release.countDown();
        }
    }

    private static TranscriptionJob job(String id, int attempts) {
        return TranscriptionJob.builder()
            .id(id)
            .clipId("clip")
            .trackIndex(0)
            .lane(TranscriptionLane.REPORT)
            .status(TranscriptionJobStatus.QUEUED)
            .attempts(attempts)
            .requestedBy(TranscriptionRequester.REPORT)
            .requestedAt(NOW)
            .createdAt(NOW)
            .updatedAt(NOW)
            .build();
    }
}
