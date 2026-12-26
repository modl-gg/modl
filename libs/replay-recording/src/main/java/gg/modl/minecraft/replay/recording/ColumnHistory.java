package gg.modl.minecraft.replay.recording;

import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.zip.DataFormatException;

final class ColumnHistory {
    private static final Comparator<PendingChange> CHANGE_ORDER = Comparator.comparingLong(PendingChange::getTime);
    private static final Comparator<TimedPacket> PARTIAL_ORDER = Comparator.comparingLong(TimedPacket::getTime);

    private final StoredPacketDecoder decoder;
    private final PathTracker path;
    private final long windowStart;
    private final Logger logger;
    private final PriorityQueue<Step> schedule = new PriorityQueue<>(
            Comparator.comparingLong(Step::time).thenComparingLong(Step::sequence));
    private final Map<Long, TrackedColumn> tracked = new HashMap<>();
    private final Map<Long, ResentChunk> resent = new HashMap<>();
    private long sequence;
    private int trackedSections;
    private long resentBlocks;

    ColumnHistory(StoredPacketDecoder decoder, PathTracker path, long windowStart, Logger logger) {
        this.decoder = decoder;
        this.path = path;
        this.windowStart = windowStart;
        this.logger = logger;
    }

    static Map<Long, Long> resendTimes(Map<Long, StoredChunk> chunks, long windowStart) {
        Map<Long, Long> times = new HashMap<>();
        for (Map.Entry<Long, StoredChunk> entry : chunks.entrySet()) {
            StoredChunk chunk = entry.getValue();
            if (chunk.openingAt(windowStart) != chunk) times.put(entry.getKey(), chunk.receivedAt());
        }
        return times;
    }

    void schedule(long key, WorldSegment segment, StoredChunk chunk) {
        StoredChunk opening = chunk.openingAt(windowStart);
        schedulePartials(key, segment, opening);
        if (opening == chunk) return;
        ResentChunk resend = new ResentChunk(chunk.receivedAt(), sequence++, segment);
        resent.put(key, resend);
        schedule.add(resend);
        schedulePartials(key, segment, chunk);
    }

    private void schedulePartials(long key, WorldSegment segment, StoredChunk chunk) {
        for (TimedPacket partial : chunk.partials()) {
            if (partial.getTime() < windowStart) continue;
            Set<Integer> touched = touchedSections(partial, segment);
            if (touched == null) continue;
            TrackedColumn entry = tracked.computeIfAbsent(key, ignored -> new TrackedColumn());
            for (int sectionY : touched) {
                if (entry.sectionYs.add(sectionY)) trackedSections++;
            }
            entry.remaining++;
            schedule.add(new PartialChunk(key, segment, partial, sequence++));
        }
    }

    void requireWithin(ReplayBounds bounds) throws ReplayTooLargeException {
        if (trackedSections > bounds.getPartialSections()) {
            throw new ReplayTooLargeException("sections changed by partial chunks", ReplayTooLargeException.Overflow.SIZE);
        }
        if (resentBlocks > bounds.getEvents()) {
            throw new ReplayTooLargeException("blocks changed by chunks sent again", ReplayTooLargeException.Overflow.HISTORY);
        }
    }

    int trackedSections() {
        return trackedSections;
    }

    int retainedSections() {
        int retained = 0;
        for (TrackedColumn entry : tracked.values()) {
            DecodedColumn column = entry.column;
            if (column != null) retained += column.sections().size();
        }
        return retained;
    }

    DecodedColumn opening(long key, StoredChunk chunk, WorldSegment segment) throws DataFormatException {
        StoredChunk copy = chunk.openingAt(windowStart);
        DecodedColumn column = decoder.decodeBase(copy, segment);
        List<PendingChange> changes = foldedChanges(copy);
        changes.addAll(recordedChanges(key, copy.receivedAt(), windowStart));
        advance(column, segment, partials(copy, Long.MIN_VALUE, windowStart), changes);
        decoder.applyLightUpdates(column, copy, segment);
        ResentChunk resend = resent.get(key);
        if (resend != null) resend.differences = resentDifferences(key, chunk, copy, segment, column);
        TrackedColumn entry = tracked.get(key);
        if (entry != null) entry.column = column.retaining(entry.sectionYs);
        return column;
    }

    private @Nullable BlockDifferences resentDifferences(long key, StoredChunk chunk, StoredChunk opened, WorldSegment segment,
                                                         DecodedColumn opening) {
        long resentAt = chunk.receivedAt();
        try {
            DecodedColumn before = opening.copyOfBlocks();
            advance(before, segment, partials(opened, windowStart, resentAt),
                    recordedChanges(key, Math.max(windowStart, opened.receivedAt()), resentAt));
            DecodedColumn after = decoder.decodeBase(chunk, segment);
            advance(after, segment, Collections.emptyList(), foldedChanges(chunk));
            Set<Integer> sectionYs = new HashSet<>(before.sectionYs());
            sectionYs.addAll(after.sectionYs());
            BlockDifferences differences = BlockDifferences.between(before, after, sectionYs);
            resentBlocks += differences.size();
            return differences;
        } catch (DataFormatException | RuntimeException e) {
            logger.log(Level.FINE, "[replay] Skipping the changes of a chunk sent again that cannot be decoded", e);
            return null;
        }
    }

    private void advance(DecodedColumn column, WorldSegment segment, List<TimedPacket> partials, List<PendingChange> changes)
            throws DataFormatException {
        partials.sort(PARTIAL_ORDER);
        changes.sort(CHANGE_ORDER);
        int nextPartial = 0;
        for (PendingChange change : changes) {
            while (nextPartial < partials.size() && partials.get(nextPartial).getTime() <= change.getTime()) {
                column.merge(decoder.decodePartial(partials.get(nextPartial++), segment));
            }
            column.set(change.getX(), change.getY(), change.getZ(), change.getState());
        }
        while (nextPartial < partials.size()) column.merge(decoder.decodePartial(partials.get(nextPartial++), segment));
    }

    long nextStepTime() {
        Step next = schedule.peek();
        return next == null ? Long.MAX_VALUE : next.time();
    }

    void replayNextStep(BlockSink sink) {
        Step next = schedule.poll();
        if (next != null) next.replay(sink);
    }

    void blockChanged(int segment, int x, int y, int z, int state) {
        if (segment < 0 || tracked.isEmpty()) return;
        TrackedColumn entry = tracked.get(BlockPositions.chunkKey(segment, x >> 4, z >> 4));
        if (entry == null || !entry.sectionYs.contains(y >> 4)) return;
        DecodedColumn column = entry.column;
        if (column != null) column.set(x, y, z, state);
    }

    private @Nullable Set<Integer> touchedSections(TimedPacket partial, WorldSegment segment) {
        try {
            return decoder.partialSections(partial, segment);
        } catch (DataFormatException | RuntimeException e) {
            logUndecodablePartial(e);
            return null;
        }
    }

    private void logUndecodablePartial(Exception failure) {
        logger.log(Level.FINE, "[replay] Skipping a partial chunk that cannot be decoded", failure);
    }

    private static List<TimedPacket> partials(StoredChunk chunk, long from, long before) {
        List<TimedPacket> partials = new ArrayList<>();
        for (TimedPacket partial : chunk.partials()) {
            if (partial.getTime() >= from && partial.getTime() < before) partials.add(partial);
        }
        return partials;
    }

    private static List<PendingChange> foldedChanges(StoredChunk chunk) {
        List<PendingChange> changes = new ArrayList<>();
        chunk.overlay().forEach((position, state, time) -> changes.add(
                new PendingChange(time, BlockPositions.x(position), BlockPositions.y(position), BlockPositions.z(position), state)));
        return changes;
    }

    private List<PendingChange> recordedChanges(long key, long from, long before) {
        List<PendingChange> changes = new ArrayList<>();
        for (PendingChange change : path.pendingFor(key)) {
            if (change.getTime() >= from && change.getTime() < before) changes.add(change);
        }
        return changes;
    }

    interface BlockSink {
        void changed(int segment, int x, int y, int z, int state);
    }

    private static final class TrackedColumn {
        private final Set<Integer> sectionYs = new HashSet<>();
        private int remaining;
        private @Nullable DecodedColumn column;
    }

    private abstract static class Step {
        private final long time;
        private final long sequence;

        private Step(long time, long sequence) {
            this.time = time;
            this.sequence = sequence;
        }

        long time() {
            return time;
        }

        long sequence() {
            return sequence;
        }

        abstract void replay(BlockSink sink);
    }

    private final class PartialChunk extends Step {
        private final long key;
        private final WorldSegment segment;
        private final TimedPacket partial;

        private PartialChunk(long key, WorldSegment segment, TimedPacket partial, long sequence) {
            super(partial.getTime(), sequence);
            this.key = key;
            this.segment = segment;
            this.partial = partial;
        }

        @Override
        void replay(BlockSink sink) {
            TrackedColumn entry = tracked.get(key);
            if (entry == null) return;
            if (--entry.remaining <= 0) tracked.remove(key);
            DecodedColumn column = entry.column;
            if (column == null) return;
            DecodedColumn changed;
            try {
                changed = decoder.decodePartial(partial, segment);
            } catch (DataFormatException | RuntimeException e) {
                logUndecodablePartial(e);
                return;
            }
            Set<Integer> sectionYs = new HashSet<>(changed.sectionYs());
            sectionYs.retainAll(entry.sectionYs);
            BlockDifferences.between(column, changed, sectionYs).forEach((x, y, z, state) -> {
                column.set(x, y, z, state);
                sink.changed(segment.getId(), x, y, z, state);
            });
        }
    }

    private final class ResentChunk extends Step {
        private final WorldSegment segment;
        private @Nullable BlockDifferences differences;

        private ResentChunk(long time, long sequence, WorldSegment segment) {
            super(time, sequence);
            this.segment = segment;
        }

        @Override
        void replay(BlockSink sink) {
            BlockDifferences changed = differences;
            if (changed == null) return;
            differences = null;
            changed.forEach((x, y, z, state) -> {
                blockChanged(segment.getId(), x, y, z, state);
                sink.changed(segment.getId(), x, y, z, state);
            });
        }
    }
}
