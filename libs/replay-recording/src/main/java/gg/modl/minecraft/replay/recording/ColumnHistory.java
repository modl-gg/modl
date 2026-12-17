package gg.modl.minecraft.replay.recording;

import gg.modl.minecraft.replay.format.ReplayLimits;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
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
    private final PriorityQueue<ScheduledPartial> schedule = new PriorityQueue<>(
            Comparator.comparingLong(ScheduledPartial::time).thenComparingLong(ScheduledPartial::sequence));
    private final Map<Long, TrackedColumn> tracked = new HashMap<>();
    private long sequence;
    private int trackedSections;

    ColumnHistory(StoredPacketDecoder decoder, PathTracker path, long windowStart, Logger logger) {
        this.decoder = decoder;
        this.path = path;
        this.windowStart = windowStart;
        this.logger = logger;
    }

    void schedule(long key, WorldSegment segment, StoredChunk chunk) {
        for (TimedPacket partial : chunk.partials()) {
            if (partial.getTime() < windowStart) continue;
            Set<Integer> touched = touchedSections(partial, segment);
            if (touched == null) continue;
            TrackedColumn entry = tracked.computeIfAbsent(key, ignored -> new TrackedColumn());
            for (int sectionY : touched) {
                if (entry.sectionYs.add(sectionY)) trackedSections++;
            }
            entry.remaining++;
            schedule.add(new ScheduledPartial(key, segment, partial, sequence++));
        }
    }

    void requireWithin(ReplayBounds bounds) throws ReplayTooLargeException {
        if (trackedSections > bounds.getPartialSections()) {
            throw new ReplayTooLargeException("sections changed by partial chunks", ReplayTooLargeException.Overflow.SIZE);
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
        DecodedColumn column = decoder.decodeBase(chunk, segment);
        List<TimedPacket> partials = partialsBeforeWindow(chunk);
        int nextPartial = 0;
        for (PendingChange change : changesBeforeWindow(key, chunk)) {
            while (nextPartial < partials.size() && partials.get(nextPartial).getTime() <= change.getTime()) {
                column.merge(decoder.decodePartial(partials.get(nextPartial++), segment));
            }
            column.set(change.getX(), change.getY(), change.getZ(), change.getState());
        }
        while (nextPartial < partials.size()) column.merge(decoder.decodePartial(partials.get(nextPartial++), segment));
        decoder.applyLightUpdates(column, chunk, segment);
        TrackedColumn entry = tracked.get(key);
        if (entry != null) entry.column = column.retaining(entry.sectionYs);
        return column;
    }

    long nextPartialTime() {
        ScheduledPartial next = schedule.peek();
        return next == null ? Long.MAX_VALUE : next.time();
    }

    void replayNextPartial(BlockSink sink) {
        ScheduledPartial next = schedule.poll();
        if (next == null) return;
        TrackedColumn entry = tracked.get(next.key);
        if (entry == null) return;
        if (--entry.remaining <= 0) tracked.remove(next.key);
        DecodedColumn column = entry.column;
        if (column == null) return;
        DecodedColumn partial;
        try {
            partial = decoder.decodePartial(next.partial, next.segment);
        } catch (DataFormatException | RuntimeException e) {
            logger.log(Level.FINE, "[replay] Skipping a partial chunk that cannot be decoded", e);
            return;
        }
        replayDifferences(next, entry, column, partial, sink);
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
            logger.log(Level.FINE, "[replay] Skipping a partial chunk that cannot be decoded", e);
            return null;
        }
    }

    private static void replayDifferences(ScheduledPartial next, TrackedColumn entry, DecodedColumn column, DecodedColumn partial,
                                          BlockSink sink) {
        int baseX = BlockPositions.chunkX(next.key) << 4;
        int baseZ = BlockPositions.chunkZ(next.key) << 4;
        int world = next.segment.getId();
        for (DecodedSection section : partial.sections()) {
            int sectionY = section.getSectionY();
            if (!column.holdsSection(sectionY) || !entry.sectionYs.contains(sectionY)) continue;
            DecodedSection current = column.section(sectionY);
            for (int localY = 0; localY < ReplayLimits.SECTION_BLOCKS_PER_AXIS; localY++) {
                for (int localZ = 0; localZ < ReplayLimits.SECTION_BLOCKS_PER_AXIS; localZ++) {
                    for (int localX = 0; localX < ReplayLimits.SECTION_BLOCKS_PER_AXIS; localX++) {
                        int index = ReplayLimits.sectionBlock(localX, localY, localZ);
                        int state = section.stateAt(index);
                        if (state == stateAt(current, index)) continue;
                        int x = baseX | localX;
                        int y = (sectionY << 4) | localY;
                        int z = baseZ | localZ;
                        column.set(x, y, z, state);
                        if (current == null) current = column.section(sectionY);
                        sink.changed(world, x, y, z, state);
                    }
                }
            }
        }
    }

    private static int stateAt(@Nullable DecodedSection section, int index) {
        return section == null ? 0 : section.stateAt(index);
    }

    private List<TimedPacket> partialsBeforeWindow(StoredChunk chunk) {
        List<TimedPacket> partials = new ArrayList<>();
        for (TimedPacket partial : chunk.partials()) {
            if (partial.getTime() < windowStart) partials.add(partial);
        }
        partials.sort(PARTIAL_ORDER);
        return partials;
    }

    private List<PendingChange> changesBeforeWindow(long key, StoredChunk chunk) {
        List<PendingChange> changes = new ArrayList<>();
        chunk.overlay().forEach((position, state, time) -> changes.add(
                new PendingChange(time, BlockPositions.x(position), BlockPositions.y(position), BlockPositions.z(position), state)));
        for (PendingChange change : path.pendingFor(key)) {
            if (change.getTime() > chunk.receivedAt()) changes.add(change);
        }
        changes.sort(CHANGE_ORDER);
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

    private static final class ScheduledPartial {
        private final long key;
        private final WorldSegment segment;
        private final TimedPacket partial;
        private final long sequence;

        private ScheduledPartial(long key, WorldSegment segment, TimedPacket partial, long sequence) {
            this.key = key;
            this.segment = segment;
            this.partial = partial;
            this.sequence = sequence;
        }

        long time() {
            return partial.getTime();
        }

        long sequence() {
            return sequence;
        }
    }
}
