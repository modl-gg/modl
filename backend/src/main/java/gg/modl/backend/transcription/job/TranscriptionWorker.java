package gg.modl.backend.transcription.job;

import gg.modl.backend.database.unit.UnitOfWork;
import gg.modl.backend.infrastructure.scheduling.ScheduledDatabaseJobs;
import gg.modl.backend.transcription.settings.TranscriptionSettingsService;
import gg.modl.backend.transcription.usage.TranscriptionLane;
import gg.modl.backend.transcription.usage.TranscriptionUsage;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@Slf4j
public class TranscriptionWorker implements DisposableBean {
    static final int MAX_THREADS = 8;
    static final String THREAD_NAME = "modl-transcription";

    private final TranscriptionJobRepository jobs;
    private final TranscriptionJobRunner runner;
    private final TranscriptionSettingsService settings;
    private final TranscriptionUsage usage;
    private final TranscriptionPauseNotice pause;
    private final ScheduledDatabaseJobs scheduled;
    private final UnitOfWork unitOfWork;
    private final Clock clock;
    private final AtomicInteger running = new AtomicInteger();
    private final ThreadPoolExecutor executor = new ThreadPoolExecutor(0, MAX_THREADS, 60, TimeUnit.SECONDS, new SynchronousQueue<>(),
        runnable -> Thread.ofPlatform().name(THREAD_NAME).daemon().unstarted(runnable), new ThreadPoolExecutor.AbortPolicy());

    public TranscriptionWorker(TranscriptionJobRepository jobs, TranscriptionJobRunner runner, TranscriptionSettingsService settings,
                               TranscriptionUsage usage, TranscriptionPauseNotice pause, ScheduledDatabaseJobs scheduled,
                               UnitOfWork unitOfWork, Clock clock) {
        this.jobs = jobs;
        this.runner = runner;
        this.settings = settings;
        this.usage = usage;
        this.pause = pause;
        this.scheduled = scheduled;
        this.unitOfWork = unitOfWork;
        this.clock = clock;
    }

    @Scheduled(fixedDelayString = "${modl.transcription.worker-interval:PT5S}", initialDelayString = "${modl.transcription.worker-delay:PT20S}")
    public void tick() {
        scheduled.run("transcription jobs", this::dispatch);
    }

    void dispatch() {
        if (settings.usable().isEmpty()) {
            if (unitOfWork.read(() -> jobs.countUnsettled(TranscriptionLane.REPORT)) > 0) {
                pause.paused(TranscriptionPauseNotice.NOT_READY);
            }
            return;
        }
        int free = Math.min(MAX_THREADS, usage.budget(TranscriptionLane.REPORT).concurrency()) - running.get();
        if (free > 0) {
            claimAndRun(free);
        }
    }

    private void claimAndRun(int free) {
        Instant now = clock.instant();
        List<TranscriptionJob> candidates = unitOfWork.read(() -> jobs.findClaimable(TranscriptionLane.REPORT, now, free));
        for (TranscriptionJob candidate : candidates) {
            if (candidate.lastAttempt()) {
                runner.exhausted(candidate);
                continue;
            }
            boolean claimed = unitOfWork.write(() -> jobs.claim(candidate, now.plus(TranscriptionJobRunner.LEASE), now));
            if (claimed) {
                start(candidate.toBuilder().attempts(candidate.attempts() + 1).status(TranscriptionJobStatus.RUNNING).build());
            }
        }
    }

    private void start(TranscriptionJob job) {
        running.incrementAndGet();
        try {
            executor.execute(() -> {
                try {
                    runner.run(job);
                } finally {
                    running.decrementAndGet();
                }
            });
        } catch (RejectedExecutionException e) {
            running.decrementAndGet();
            log.debug("Transcription job {} waits for a free worker", job.id());
            Instant now = clock.instant();
            unitOfWork.write(() -> jobs.retryLater(job.id(), job.attempts(), false, "BUSY", 0, now, now));
        }
    }

    @Override
    public void destroy() {
        executor.shutdownNow();
    }
}
