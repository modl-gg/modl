package gg.modl.backend.transcription.job;

import gg.modl.backend.database.UnitOfWork;
import gg.modl.backend.infrastructure.scheduling.ScheduledDatabaseJobs;
import gg.modl.backend.transcription.settings.TranscriptionSettingsService;
import gg.modl.backend.transcription.usage.TranscriptionLane;
import gg.modl.backend.transcription.usage.TranscriptionUsage;
import java.time.Clock;
import java.time.Instant;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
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
    private static final List<TranscriptionLane> LANE_ORDER = List.of(TranscriptionLane.REPORT, TranscriptionLane.LIVE);

    private final TranscriptionJobRepository jobs;
    private final TranscriptionJobRunner runner;
    private final TranscriptionSettingsService settings;
    private final TranscriptionUsage usage;
    private final TranscriptionPauseNotice pause;
    private final ScheduledDatabaseJobs scheduled;
    private final UnitOfWork unitOfWork;
    private final Clock clock;
    private final Map<TranscriptionLane, AtomicInteger> running = new EnumMap<>(TranscriptionLane.class);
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
        for (TranscriptionLane lane : TranscriptionLane.values()) {
            running.put(lane, new AtomicInteger());
        }
    }

    @Scheduled(fixedDelayString = "${modl.transcription.worker-interval:PT5S}", initialDelayString = "${modl.transcription.worker-delay:PT20S}")
    public void tick() {
        scheduled.run("transcription jobs", this::dispatch);
    }

    void dispatch() {
        boolean ready = settings.usable().isPresent();
        for (TranscriptionLane lane : LANE_ORDER) {
            if (!ready) {
                if (unitOfWork.read(() -> jobs.countUnsettled(lane)) > 0) {
                    pause.paused(TranscriptionPauseNotice.NOT_READY);
                }
                continue;
            }
            int free = Math.min(MAX_THREADS, usage.budget(lane).concurrency()) - counter(lane).get();
            if (free > 0) {
                claimAndRun(lane, free);
            }
        }
    }

    private void claimAndRun(TranscriptionLane lane, int free) {
        Instant now = clock.instant();
        List<TranscriptionJob> candidates = unitOfWork.read(() -> jobs.findClaimable(lane, now, free));
        for (TranscriptionJob candidate : candidates) {
            if (candidate.lastAttempt()) {
                exhausted(candidate, now);
                continue;
            }
            boolean claimed = unitOfWork.write(() -> jobs.claim(candidate, now.plus(TranscriptionJobRunner.LEASE), now));
            if (claimed) {
                start(lane, candidate.toBuilder().attempts(candidate.attempts() + 1).status(TranscriptionJobStatus.RUNNING).build());
            }
        }
    }

    private void exhausted(TranscriptionJob job, Instant now) {
        unitOfWork.write(() -> jobs.finish(job.id(), job.attempts(), new TranscriptionJobRepository.Settlement(TranscriptionJobStatus.FAILED,
            job.provider(), job.model(), "ATTEMPTS_EXHAUSTED", job.submittedMs()), now));
    }

    private void start(TranscriptionLane lane, TranscriptionJob job) {
        AtomicInteger counter = counter(lane);
        counter.incrementAndGet();
        try {
            executor.execute(() -> {
                try {
                    runner.run(job);
                } finally {
                    counter.decrementAndGet();
                }
            });
        } catch (RejectedExecutionException e) {
            counter.decrementAndGet();
            log.debug("Transcription job {} waits for a free worker", job.id());
            Instant now = clock.instant();
            unitOfWork.write(() -> jobs.retryLater(job.id(), job.attempts(), false, "BUSY", now, now));
        }
    }

    private AtomicInteger counter(TranscriptionLane lane) {
        AtomicInteger counter = running.get(lane);
        if (counter == null) {
            throw new IllegalStateException("No counter for " + lane);
        }
        return counter;
    }

    @Override
    public void destroy() {
        executor.shutdownNow();
    }
}
