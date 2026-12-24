package gg.modl.backend.livemoderation.voice;

import gg.modl.backend.livemoderation.ingest.FairServerQueue;
import java.time.Instant;
import java.util.Comparator;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

@Component
public class SegmentQueue {
    static final int HEAP_DIVISOR = 25;
    static final long MIN_BYTES = 4L * 1024 * 1024;
    static final long MAX_BYTES = 256L * 1024 * 1024;

    private final FairServerQueue<LiveSegment> queue;

    @Autowired
    public SegmentQueue() {
        this(capacityFor(Runtime.getRuntime().maxMemory()));
    }

    SegmentQueue(long capacityBytes) {
        this.queue = new FairServerQueue<>(capacityBytes, segment -> segment.oggOpus().size());
    }

    static long capacityFor(long maxMemory) {
        return Math.max(MIN_BYTES, Math.min(MAX_BYTES, maxMemory / HEAP_DIVISOR));
    }

    public boolean offer(LiveSegment segment) {
        return queue.offer(segment.serverName(), segment);
    }

    Optional<LiveSegment> poll(long timeout, TimeUnit unit) throws InterruptedException {
        return queue.poll(timeout, unit);
    }

    public Optional<Instant> oldestReceivedAt() {
        return queue.first(Comparator.comparing(LiveSegment::receivedAt)).map(LiveSegment::receivedAt);
    }

    public long bytes() {
        return queue.weight();
    }

    public long capacityBytes() {
        return queue.capacity();
    }

    long takeDropped() {
        return queue.takeDropped();
    }

    void clear() {
        queue.clear();
    }
}
