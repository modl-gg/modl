package gg.modl.backend.livemoderation.voice;

import gg.modl.backend.infrastructure.scheduling.EnduringLoop;
import gg.modl.backend.livemoderation.LiveStats;
import gg.modl.backend.livemoderation.settings.LiveModerationSettingsStore;
import gg.modl.backend.transcription.usage.TranscriptionLane;
import gg.modl.backend.transcription.usage.TranscriptionUsage;
import gg.modl.backend.update.commit.InstanceCommittedEvent;
import jakarta.annotation.PreDestroy;
import java.time.Duration;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.Semaphore;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

@Component
@Slf4j
public class LiveVoiceIngest {
    static final String THREAD_NAME = "modl-live-voice";
    static final String WORKER_NAME = "modl-live-transcription";
    static final int MAX_WORKERS = 8;
    static final Duration TICK = Duration.ofSeconds(1);

    private final LiveModerationSettingsStore settings;
    private final LiveVoicePipeline pipeline;
    private final SegmentQueue queue;
    private final TranscriptionUsage usage;
    private final LiveStats stats;
    private final AtomicBoolean running = new AtomicBoolean();
    private final AtomicInteger inFlight = new AtomicInteger();
    private final Semaphore finished = new Semaphore(0);
    private final ThreadPoolExecutor workers = workerPool();
    private volatile @Nullable Thread dispatcher;
    private int workerLimit;
    private long nextTick;

    public LiveVoiceIngest(LiveModerationSettingsStore settings, LiveVoicePipeline pipeline, SegmentQueue queue, TranscriptionUsage usage,
                           LiveStats stats) {
        this.settings = settings;
        this.pipeline = pipeline;
        this.queue = queue;
        this.usage = usage;
        this.stats = stats;
    }

    private static ThreadPoolExecutor workerPool() {
        ThreadPoolExecutor pool = new ThreadPoolExecutor(MAX_WORKERS, MAX_WORKERS, 60, TimeUnit.SECONDS, new LinkedBlockingQueue<>(),
            Thread.ofPlatform().daemon().name(WORKER_NAME).factory(), new ThreadPoolExecutor.AbortPolicy());
        pool.allowCoreThreadTimeOut(true);
        return pool;
    }

    @EventListener
    public void instanceCommitted(InstanceCommittedEvent committed) {
        if (running.compareAndSet(false, true)) {
            dispatcher = Thread.ofPlatform().daemon().name(THREAD_NAME).start(this::run);
        }
    }

    @PreDestroy
    public void stop() {
        running.set(false);
        Thread current = dispatcher;
        if (current != null) {
            current.interrupt();
        }
        workers.shutdownNow();
        queue.clear();
    }

    private void run() {
        nextTick = System.nanoTime();
        EnduringLoop.run(running::get, this::takeTurn);
    }

    private void takeTurn() throws InterruptedException {
        long wait = Math.max(0, nextTick - System.nanoTime());
        if (hasFreeWorker()) {
            queue.poll(wait, TimeUnit.NANOSECONDS).ifPresent(this::start);
        } else if (finished.tryAcquire(wait, TimeUnit.NANOSECONDS)) {
            finished.drainPermits();
        }
        if (System.nanoTime() >= nextTick) {
            nextTick = System.nanoTime() + TICK.toNanos();
            tick();
        }
    }

    private boolean hasFreeWorker() {
        return inFlight.get() < workerLimit;
    }

    private void start(LiveSegment segment) {
        inFlight.incrementAndGet();
        try {
            workers.execute(() -> {
                try {
                    process(segment);
                } finally {
                    inFlight.decrementAndGet();
                    finished.release();
                }
            });
        } catch (RejectedExecutionException stopped) {
            inFlight.decrementAndGet();
            stats.add(LiveStats.Counter.DROPPED_SEGMENTS, 1);
        } catch (Error failed) {
            inFlight.decrementAndGet();
            throw failed;
        }
    }

    private void process(LiveSegment segment) {
        try {
            pipeline.process(segment);
        } catch (RuntimeException failed) {
            log.warn("Live moderation could not process a voice segment", failed);
        }
    }

    private void tick() {
        try {
            workerLimit = Math.min(MAX_WORKERS, usage.budget(TranscriptionLane.LIVE).concurrency());
            if (!settings.current().voiceMode().processes()) {
                queue.clear();
            }
            stats.add(LiveStats.Counter.DROPPED_SEGMENTS, queue.takeDropped());
            pipeline.tick();
        } catch (RuntimeException failed) {
            log.warn("Live voice moderation tick failed", failed);
        }
    }
}
