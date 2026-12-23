package gg.modl.backend.livemoderation.ingest;

import gg.modl.backend.livemoderation.LiveModerationNotices;
import gg.modl.backend.livemoderation.LiveStats;
import gg.modl.backend.livemoderation.settings.LiveModerationSettingsStore;
import gg.modl.backend.player.service.ChatLinesStored;
import gg.modl.backend.player.service.StoredChatLine;
import gg.modl.backend.update.commit.InstanceCommittedEvent;
import jakarta.annotation.PreDestroy;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

@Component
@Slf4j
public class LiveChatIngest {
    static final String THREAD_NAME = "modl-live";
    static final long BYTES_PER_QUEUED_LINE = 2_048;
    static final int MIN_CAPACITY = 1_000;
    static final int MAX_CAPACITY = 50_000;
    static final Duration TICK = Duration.ofSeconds(1);
    static final Duration DROP_REPORT = Duration.ofMinutes(1);

    private final LiveModerationSettingsStore settings;
    private final LivePipeline pipeline;
    private final LiveModerationNotices notices;
    private final LiveStats stats;
    private final Clock clock;
    private final FairServerQueue<ReceivedLine> queue;
    private final AtomicBoolean running = new AtomicBoolean();
    private volatile @Nullable Thread worker;

    public LiveChatIngest(LiveModerationSettingsStore settings, LivePipeline pipeline, LiveModerationNotices notices, LiveStats stats,
                          Clock clock) {
        this.settings = settings;
        this.pipeline = pipeline;
        this.notices = notices;
        this.stats = stats;
        this.clock = clock;
        this.queue = new FairServerQueue<>(capacityFor(Runtime.getRuntime().maxMemory()));
    }

    static int capacityFor(long maxMemory) {
        long share = maxMemory / 64 / BYTES_PER_QUEUED_LINE;
        return (int) Math.max(MIN_CAPACITY, Math.min(MAX_CAPACITY, share));
    }

    @EventListener
    public void instanceCommitted(InstanceCommittedEvent committed) {
        if (running.compareAndSet(false, true)) {
            worker = Thread.ofPlatform().daemon().name(THREAD_NAME).start(this::run);
        }
    }

    @EventListener
    public void chatLinesStored(ChatLinesStored stored) {
        if (!running.get() || !settings.current().chatMode().ingests()) {
            return;
        }
        Instant receivedAt = clock.instant();
        for (StoredChatLine line : stored.lines()) {
            queue.offer(line.serverName(), new ReceivedLine(line, receivedAt));
        }
    }

    public int queued() {
        return queue.size();
    }

    @PreDestroy
    public void stop() {
        running.set(false);
        Thread current = worker;
        if (current != null) {
            current.interrupt();
        }
        queue.clear();
    }

    private void run() {
        long nextTick = System.nanoTime();
        long nextDropReport = System.nanoTime() + DROP_REPORT.toNanos();
        while (running.get()) {
            try {
                long wait = Math.max(0, nextTick - System.nanoTime());
                Optional<ReceivedLine> line = queue.poll(wait, TimeUnit.NANOSECONDS);
                line.ifPresent(this::process);
                long now = System.nanoTime();
                if (now >= nextTick) {
                    nextTick = now + TICK.toNanos();
                    tick();
                }
                if (now >= nextDropReport) {
                    nextDropReport = now + DROP_REPORT.toNanos();
                    reportDrops();
                }
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                return;
            }
        }
    }

    private void process(ReceivedLine line) {
        try {
            pipeline.accept(line);
        } catch (RuntimeException failed) {
            log.warn("Live moderation could not process a chat line", failed);
        }
    }

    private void tick() {
        try {
            pipeline.tick();
        } catch (RuntimeException failed) {
            log.warn("Live moderation tick failed", failed);
        }
    }

    private void reportDrops() {
        long dropped = queue.takeDropped();
        stats.add(LiveStats.Counter.DROPPED_LINES, dropped);
        notices.droppedInLastMinute(dropped);
    }
}
