package gg.modl.minecraft.replay.recording;

import gg.modl.evidence.budget.MemoryLeases;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;

final class ChunkStore {
    private static final long ORPHAN_LIGHT_MS = 5_000L;
    private static final long LIGHT_CARRY_MS = 2_000L;
    private static final int MAX_ORPHAN_LIGHT = 2048;

    private final Map<Long, StoredChunk> chunks = new HashMap<>();
    private final Map<Long, TimedPacket> orphanLight = new HashMap<>();
    private final ExpiryQueue unloads = new ExpiryQueue();
    private final ExpiryQueue resends = new ExpiryQueue();
    private final ExpiryQueue orphanExpiries = new ExpiryQueue();
    private final MemoryLeases memory;
    private final AtomicLong retainedBytes = new AtomicLong();
    private int lowestSegment = Integer.MAX_VALUE;

    private final ExpiryQueue.Expiring unloadedChunks = new ExpiryQueue.Expiring() {
        @Override
        public long expiresAt(long key) {
            StoredChunk chunk = chunks.get(key);
            return chunk == null || chunk.unloadedAt() < 0 ? ExpiryQueue.NOT_EXPIRING : chunk.unloadedAt();
        }

        @Override
        public void expire(long key) {
            StoredChunk chunk = chunks.remove(key);
            if (chunk != null) forget(chunk);
        }
    };

    private final ExpiryQueue.Expiring earlierCopies = new ExpiryQueue.Expiring() {
        @Override
        public long expiresAt(long key) {
            StoredChunk chunk = chunks.get(key);
            return chunk == null || chunk.earlier() == null ? ExpiryQueue.NOT_EXPIRING : chunk.earlierUntil();
        }

        @Override
        public void expire(long key) {
            StoredChunk chunk = chunks.get(key);
            if (chunk != null) forgetEarlier(chunk);
        }
    };

    private final ExpiryQueue.Expiring orphans = new ExpiryQueue.Expiring() {
        @Override
        public long expiresAt(long key) {
            TimedPacket light = orphanLight.get(key);
            return light == null ? ExpiryQueue.NOT_EXPIRING : light.getTime();
        }

        @Override
        public void expire(long key) {
            TimedPacket light = orphanLight.remove(key);
            if (light != null) free(light.getPacket().retainedBytes());
        }
    };

    ChunkStore(MemoryLeases memory) {
        this.memory = memory;
    }

    void store(int segment, int chunkX, int chunkZ, RawPacket packet, int bulkIndex, long time) {
        long key = BlockPositions.chunkKey(segment, chunkX, chunkZ);
        StoredChunk previous = chunks.remove(key);
        if (packet.retain()) charge(packet.retainedBytes());
        StoredChunk chunk = new StoredChunk(packet, bulkIndex, time);
        chunks.put(key, chunk);
        lowestSegment = Math.min(lowestSegment, segment);
        charge(chunk.retainedBytes());
        if (previous != null) {
            for (TimedPacket light : previous.lightSince(time - LIGHT_CARRY_MS)) attachLight(chunk, new TimedPacket(light.getPacket(), light.getTime()));
            keepAsEarlier(chunk, previous);
            resends.add(key, time);
        }
        TimedPacket orphan = orphanLight.remove(key);
        if (orphan != null) {
            free(orphan.getPacket().retainedBytes());
            attachLight(chunk, orphan);
        }
    }

    private void keepAsEarlier(StoredChunk chunk, StoredChunk previous) {
        StoredChunk oldest = previous.dropEarlier();
        if (oldest == null) {
            chunk.keepEarlier(previous, chunk.receivedAt());
            return;
        }
        chunk.keepEarlier(oldest, previous.earlierUntil());
        forget(previous);
    }

    void storePartial(int segment, int chunkX, int chunkZ, RawPacket packet, long time) {
        StoredChunk chunk = chunks.get(BlockPositions.chunkKey(segment, chunkX, chunkZ));
        if (chunk == null) return;
        long before = chunk.retainedBytes();
        if (chunk.addPartial(new TimedPacket(packet, time))) adjust(chunk.retainedBytes() - before);
    }

    void storeLight(int segment, int chunkX, int chunkZ, RawPacket update, long time) {
        long key = BlockPositions.chunkKey(segment, chunkX, chunkZ);
        StoredChunk chunk = chunks.get(key);
        TimedPacket light = new TimedPacket(update, time);
        if (chunk != null) {
            attachLight(chunk, light);
            return;
        }
        if (orphanLight.size() >= MAX_ORPHAN_LIGHT) return;
        TimedPacket replaced = orphanLight.put(key, light);
        orphanExpiries.add(key, time);
        charge(update.retainedBytes());
        if (replaced != null) free(replaced.getPacket().retainedBytes());
    }

    private void attachLight(StoredChunk chunk, TimedPacket light) {
        charge(light.getPacket().retainedBytes());
        TimedPacket dropped = chunk.addLightUpdate(light);
        if (dropped != null) freeShared(dropped.getPacket());
    }

    void unload(int segment, int chunkX, int chunkZ, long time) {
        long key = BlockPositions.chunkKey(segment, chunkX, chunkZ);
        StoredChunk chunk = chunks.get(key);
        if (chunk == null) return;
        chunk.unload(time);
        unloads.add(key, time);
    }

    void unloadAll(int segment, long time) {
        for (Map.Entry<Long, StoredChunk> entry : chunks.entrySet()) {
            long key = entry.getKey();
            StoredChunk chunk = entry.getValue();
            if (BlockPositions.chunkSegment(key) != segment || chunk.unloadedAt() >= 0) continue;
            chunk.unload(time);
            unloads.add(key, time);
        }
    }

    void fold(int segment, long time, int x, int y, int z, int state) {
        if (segment < 0) return;
        long key = BlockPositions.chunkKey(segment, x >> 4, z >> 4);
        StoredChunk chunk = chunks.get(key);
        if (chunk == null) return;
        StoredChunk copy = chunk.copyAt(time);
        long before = copy.retainedBytes();
        if (copy.overlay(time, x, y, z, state)) {
            adjust(copy.retainedBytes() - before);
        } else if (copy == chunk) {
            chunks.remove(key);
            forget(chunk);
        } else {
            forgetEarlier(chunk);
        }
    }

    void evict(long unloadedBefore, int oldestSegment, long now) {
        unloads.expireBefore(unloadedBefore, unloadedChunks);
        resends.expireBefore(unloadedBefore, earlierCopies);
        if (oldestSegment > lowestSegment) evictSegmentsBefore(oldestSegment);
        orphanExpiries.expireBefore(now - ORPHAN_LIGHT_MS, orphans);
    }

    private void evictSegmentsBefore(int oldestSegment) {
        int lowest = Integer.MAX_VALUE;
        Iterator<Map.Entry<Long, StoredChunk>> iterator = chunks.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<Long, StoredChunk> entry = iterator.next();
            int segment = BlockPositions.chunkSegment(entry.getKey());
            if (segment < oldestSegment) {
                iterator.remove();
                forget(entry.getValue());
            } else {
                lowest = Math.min(lowest, segment);
            }
        }
        lowestSegment = lowest;
    }

    int pendingExpiries() {
        return unloads.size() + resends.size() + orphanExpiries.size();
    }

    long shedFarthest(int segment, int chunkX, int chunkZ, int keepRadiusChunks, long bytesToFree) {
        if (bytesToFree <= 0 || chunks.isEmpty()) return 0;
        long keep = keepRadiusChunks < 0 ? -1 : keepRadiusChunks;
        List<Long> candidates = new ArrayList<>();
        for (Long key : chunks.keySet()) {
            if (distance(key, segment, chunkX, chunkZ) > keep) candidates.add(key);
        }
        candidates.sort((left, right) -> Long.compare(distance(right, segment, chunkX, chunkZ), distance(left, segment, chunkX, chunkZ)));
        long before = retainedBytes.get();
        for (Long key : candidates) {
            if (before - retainedBytes.get() >= bytesToFree) break;
            StoredChunk chunk = chunks.get(key);
            if (chunk != null) forgetEarlier(chunk);
        }
        for (Long key : candidates) {
            if (before - retainedBytes.get() >= bytesToFree) break;
            StoredChunk chunk = chunks.remove(key);
            if (chunk != null) forget(chunk);
        }
        return before - retainedBytes.get();
    }

    private static long distance(long key, int segment, int chunkX, int chunkZ) {
        if (BlockPositions.chunkSegment(key) != segment) return Long.MAX_VALUE;
        return BlockPositions.chunkDistance(key, chunkX, chunkZ);
    }

    Map<Long, StoredChunk> snapshot(Set<Object> pinned) {
        Map<Long, StoredChunk> copy = new HashMap<>(chunks.size() * 2);
        for (Map.Entry<Long, StoredChunk> entry : chunks.entrySet()) {
            StoredChunk chunk = entry.getValue().snapshot();
            chunk.pinPackets(pinned);
            copy.put(entry.getKey(), chunk);
        }
        return copy;
    }

    long retainedBytes() {
        return retainedBytes.get();
    }

    int size() {
        return chunks.size();
    }

    void clear() {
        for (TimedPacket light : orphanLight.values()) free(light.getPacket().retainedBytes());
        orphanLight.clear();
        orphanExpiries.clear();
        unloads.clear();
        resends.clear();
        lowestSegment = Integer.MAX_VALUE;
        List<StoredChunk> all = new ArrayList<>(chunks.values());
        chunks.clear();
        for (StoredChunk chunk : all) forget(chunk);
    }

    private void forget(StoredChunk chunk) {
        for (StoredChunk copy : chunk.copies()) {
            free(copy.ownBytes());
            for (TimedPacket partial : copy.partials()) freeShared(partial.getPacket());
            for (TimedPacket light : copy.lightUpdates()) freeShared(light.getPacket());
            if (copy.packet().release()) freeShared(copy.packet());
        }
    }

    private void forgetEarlier(StoredChunk chunk) {
        StoredChunk earlier = chunk.dropEarlier();
        if (earlier != null) forget(earlier);
    }

    private void charge(long bytes) {
        retainedBytes.addAndGet(bytes);
        memory.charge(bytes);
    }

    private void free(long bytes) {
        retainedBytes.addAndGet(-bytes);
        memory.free(bytes);
    }

    private void adjust(long delta) {
        if (delta >= 0) charge(delta);
        else free(-delta);
    }

    private void freeShared(RawPacket packet) {
        long bytes = packet.retainedBytes();
        retainedBytes.addAndGet(-bytes);
        memory.freeShared(packet, bytes);
    }
}
