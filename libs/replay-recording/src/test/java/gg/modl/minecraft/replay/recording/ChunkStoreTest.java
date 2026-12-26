package gg.modl.minecraft.replay.recording;

import gg.modl.evidence.budget.EvidenceShare;
import gg.modl.evidence.budget.MemoryLeases;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChunkStoreTest {
    private static final DeflaterPool DEFLATERS = new DeflaterPool(1);

    private static RawPacket packet(int size) {
        return RawPacket.compress(RawPacket.CHUNK_DATA, new byte[size], DEFLATERS);
    }

    @Test
    void everyStoredByteIsReleasedAgain() {
        EvidenceShare budget = TestBudgets.share(Long.MAX_VALUE);
        ChunkStore store = new ChunkStore(new MemoryLeases(budget));
        store.storeLight(0, 1, 1, packet(64), 0);
        store.store(0, 1, 1, packet(4096), -1, 1);
        store.store(0, 1, 1, packet(4096), -1, 2);
        store.storeLight(0, 1, 1, packet(64), 3);
        store.storePartial(0, 1, 1, packet(512), 4);
        store.fold(0, 5, 17, 70, 18, 1);
        RawPacket bulk = RawPacket.compress(RawPacket.LEGACY_BULK, new byte[2048], DEFLATERS);
        store.store(0, 2, 2, bulk, 0, 6);
        store.store(0, 3, 3, bulk, 1, 6);
        assertTrue(budget.usedBytes() > 0);
        assertEquals(budget.usedBytes(), store.retainedBytes());
        store.clear();
        assertEquals(0, budget.usedBytes());
        assertEquals(0, store.retainedBytes());
    }

    @Test
    void sheddingKeepsChunksInsideTheRadiusUntilNothingElseIsLeft() {
        EvidenceShare budget = TestBudgets.share(Long.MAX_VALUE);
        ChunkStore store = new ChunkStore(new MemoryLeases(budget));
        store.store(0, 0, 0, packet(256), -1, 0);
        store.store(0, 20, 0, packet(256), -1, 0);
        assertTrue(store.shedFarthest(0, 0, 0, 5, Long.MAX_VALUE) > 0);
        assertEquals(0, store.shedFarthest(0, 0, 0, 5, Long.MAX_VALUE));
        assertEquals(1, store.size());
        assertTrue(store.shedFarthest(0, 0, 0, -1, 1) > 0);
        assertEquals(0, store.size());
    }

    @Test
    void oneSheddingPassFreesTheFarthestChunksFirstUntilEnoughIsFree() {
        EvidenceShare budget = TestBudgets.share(Long.MAX_VALUE);
        ChunkStore store = new ChunkStore(new MemoryLeases(budget));
        for (int x = 0; x < 50; x++) store.store(0, x, 0, packet(256), -1, 0);
        store.store(1, 0, 0, packet(256), -1, 0);
        long oneChunk = store.retainedBytes() / 51;

        store.shedFarthest(0, 0, 0, -1, oneChunk * 3);

        assertEquals(48, store.size());
        assertEquals(budget.usedBytes(), store.retainedBytes());
        assertEquals(0, store.shedFarthest(0, 0, 0, 0, 0));
        store.shedFarthest(0, 0, 0, 0, oneChunk);
        assertEquals(47, store.size());
        store.shedFarthest(0, 0, 0, 46, Long.MAX_VALUE);
        assertEquals(47, store.size());
    }

    @Test
    void foldedBlockChangesKeepTheTimeOfTheirLatestChange() {
        ChunkStore store = new ChunkStore(new MemoryLeases(TestBudgets.share(Long.MAX_VALUE)));
        store.store(0, 1, 1, packet(256), -1, 10);
        store.fold(0, 5, 17, 70, 18, 1);
        store.fold(0, 20, 17, 70, 18, 2);
        store.fold(0, 30, 17, 70, 18, 3);
        store.fold(0, 25, 20, 64, 30, 4);

        StoredChunk chunk = store.snapshot(MemoryLeases.identitySet()).get(BlockPositions.chunkKey(0, 1, 1));
        assertNotNull(chunk);
        List<String> entries = new ArrayList<>();
        chunk.overlay().forEach((position, state, time) -> entries.add(BlockPositions.x(position) + "," + BlockPositions.y(position) + ","
                + BlockPositions.z(position) + "=" + state + "@" + time));
        Collections.sort(entries);
        assertEquals(Arrays.asList("17,70,18=3@30", "20,64,30=4@25"), entries);
    }

    @Test
    void theRadiusPassKeepsTheSameSquareTheCaptureIncludes() {
        EvidenceShare budget = TestBudgets.share(Long.MAX_VALUE);
        ChunkStore store = new ChunkStore(new MemoryLeases(budget));
        store.store(0, 2, 2, packet(256), -1, 0);
        store.store(0, -2, 2, packet(256), -1, 0);
        store.store(0, 3, 0, packet(256), -1, 0);

        assertTrue(store.shedFarthest(0, 0, 0, 2, Long.MAX_VALUE) > 0);

        assertEquals(2, store.size());
        assertEquals(0, store.shedFarthest(0, 0, 0, 2, Long.MAX_VALUE));
        assertEquals(2, BlockPositions.chunkDistance(BlockPositions.chunkKey(0, 2, 2), 0, 0));
        assertEquals(budget.usedBytes(), store.retainedBytes());
    }

    @Test
    void chunkKeysKeepTheirWorldSegmentAndPosition() {
        for (int segment : new int[]{0, 1, 4096, BlockPositions.MAX_SEGMENT}) {
            long key = BlockPositions.chunkKey(segment, -5, 7);
            assertEquals(segment, BlockPositions.chunkSegment(key));
            assertEquals(-5, BlockPositions.chunkX(key));
            assertEquals(7, BlockPositions.chunkZ(key));
        }
    }

    @Test
    void aChunkKeyNeedsASegmentItCanHold() {
        assertThrows(IllegalArgumentException.class, () -> BlockPositions.chunkKey(-1, 0, 0));
        assertThrows(IllegalArgumentException.class, () -> BlockPositions.chunkKey(BlockPositions.MAX_SEGMENT + 1, 0, 0));
    }

    @Test
    void chunksOfOlderWorldsAndLongUnloadedChunksAreEvicted() {
        EvidenceShare budget = TestBudgets.share(Long.MAX_VALUE);
        ChunkStore store = new ChunkStore(new MemoryLeases(budget));
        store.store(0, 0, 0, packet(256), -1, 0);
        store.store(1, 0, 0, packet(256), -1, 0);
        store.store(1, 1, 0, packet(256), -1, 0);
        store.unload(1, 1, 0, 10);
        store.evict(100, 1, 200);
        assertEquals(1, store.size());
        store.clear();
        assertEquals(0, budget.usedBytes());
    }

    @Test
    void aChunkSentAgainAfterItsUnloadIsKeptWhenTheOldUnloadExpires() {
        EvidenceShare budget = TestBudgets.share(Long.MAX_VALUE);
        ChunkStore store = new ChunkStore(new MemoryLeases(budget));
        store.store(0, 0, 0, packet(256), -1, 0);
        store.unload(0, 0, 0, 10);
        store.store(0, 0, 0, packet(256), -1, 20);
        store.store(0, 1, 0, packet(256), -1, 20);
        store.unload(0, 1, 0, 30);
        store.unload(0, 1, 0, 150);

        store.evict(100, 0, 100);

        assertEquals(2, store.size());
        assertEquals(1, store.pendingExpiries());
        store.evict(200, 0, 200);
        assertEquals(1, store.size());
        assertEquals(0, store.pendingExpiries());
        assertEquals(budget.usedBytes(), store.retainedBytes());
    }

    @Test
    void evictionOnlyVisitsWhatExpiresAndForgetsItsBookkeeping() {
        EvidenceShare budget = TestBudgets.share(Long.MAX_VALUE);
        ChunkStore store = new ChunkStore(new MemoryLeases(budget));
        for (int x = 0; x < 100; x++) store.store(0, x, 0, packet(64), -1, x);
        for (int x = 0; x < 100; x += 2) store.unload(0, x, 0, 1_000 + x);

        store.evict(1_050, 0, 1_050);

        assertEquals(75, store.size());
        assertEquals(25, store.pendingExpiries());
        store.evict(10_000, 0, 10_000);
        assertEquals(50, store.size());
        assertEquals(0, store.pendingExpiries());
        assertEquals(budget.usedBytes(), store.retainedBytes());
    }

    @Test
    void orphanLightExpiresUnlessAChunkAdoptedOrANewerUpdateReplacedIt() {
        EvidenceShare budget = TestBudgets.share(Long.MAX_VALUE);
        ChunkStore store = new ChunkStore(new MemoryLeases(budget));
        store.storeLight(0, 1, 1, packet(64), 0);
        store.storeLight(0, 2, 2, packet(64), 0);
        store.storeLight(0, 2, 2, packet(64), 4_000);
        store.storeLight(0, 3, 3, packet(64), 0);
        store.store(0, 3, 3, packet(256), -1, 100);

        store.evict(0, 0, 6_000);

        assertEquals(1, store.pendingExpiries());
        assertEquals(budget.usedBytes(), store.retainedBytes());
        store.store(0, 1, 1, packet(256), -1, 6_000);
        store.store(0, 2, 2, packet(256), -1, 6_000);
        assertEquals(1, store.snapshot(MemoryLeases.identitySet()).get(BlockPositions.chunkKey(0, 2, 2)).lightUpdates().size());
        assertEquals(0, store.snapshot(MemoryLeases.identitySet()).get(BlockPositions.chunkKey(0, 1, 1)).lightUpdates().size());
        store.clear();
        assertEquals(0, budget.usedBytes());
        assertEquals(0, store.pendingExpiries());
    }

    @Test
    void chunksOfAnOlderWorldAreDroppedOnceTheWorldIsLeft() {
        EvidenceShare budget = TestBudgets.share(Long.MAX_VALUE);
        ChunkStore store = new ChunkStore(new MemoryLeases(budget));
        store.store(0, 0, 0, packet(256), -1, 0);
        store.store(1, 0, 0, packet(256), -1, 0);
        store.store(2, 0, 0, packet(256), -1, 0);

        store.evict(0, 0, 0);
        assertEquals(3, store.size());
        store.evict(0, 2, 0);
        assertEquals(1, store.size());
        store.evict(0, 2, 0);
        assertEquals(1, store.size());
        assertEquals(budget.usedBytes(), store.retainedBytes());
    }

    @Test
    void aChunkUnloadedAndReloadedManyTimesKeepsOneExpiryAndExpiresAtItsLastUnload() {
        EvidenceShare budget = TestBudgets.share(Long.MAX_VALUE);
        ChunkStore store = new ChunkStore(new MemoryLeases(budget));
        for (int round = 0; round < 1_000; round++) {
            store.store(0, 4, 4, packet(64), -1, round * 10L);
            store.unload(0, 4, 4, round * 10L + 5);
        }
        store.storeLight(0, 9, 9, packet(64), 0);
        for (int round = 1; round < 1_000; round++) store.storeLight(0, 9, 9, packet(64), round);

        assertEquals(3, store.pendingExpiries());
        store.evict(9_000, 0, 0);
        assertEquals(1, store.size());
        assertEquals(2, store.pendingExpiries());
        store.evict(10_000, 0, 5_000 + 999);
        assertEquals(0, store.size());
        assertEquals(1, store.pendingExpiries());
        store.evict(10_000, 0, 5_000 + 1_000);
        assertEquals(0, store.pendingExpiries());
        assertEquals(0, budget.usedBytes());
    }

    @Test
    void theCopyBeforeAResendIsChargedUntilTheWindowHasPassedTheResend() {
        EvidenceShare budget = TestBudgets.share(Long.MAX_VALUE);
        ChunkStore store = new ChunkStore(new MemoryLeases(budget));
        store.store(0, 0, 0, packet(256), -1, 0);
        long oneCopy = store.retainedBytes();

        store.store(0, 0, 0, packet(256), -1, 100);

        assertEquals(2 * oneCopy, store.retainedBytes());
        store.evict(100, 0, 100);
        assertEquals(2 * oneCopy, store.retainedBytes());
        store.evict(101, 0, 101);
        assertEquals(oneCopy, store.retainedBytes());
        assertEquals(1, store.size());
        assertEquals(0, store.pendingExpiries());
        assertEquals(budget.usedBytes(), store.retainedBytes());
    }

    @Test
    void ofThreeCopiesTheOldestAndTheNewestStayUntilTheFirstResendHasPassed() {
        EvidenceShare budget = TestBudgets.share(Long.MAX_VALUE);
        ChunkStore store = new ChunkStore(new MemoryLeases(budget));
        store.store(0, 0, 0, packet(256), -1, 0);
        long oneCopy = store.retainedBytes();
        store.store(0, 0, 0, packet(256), -1, 10);
        store.store(0, 0, 0, packet(256), -1, 20);

        assertEquals(2 * oneCopy, store.retainedBytes());
        StoredChunk newest = onlyChunk(store);
        StoredChunk oldest = newest.earlier();
        assertNotNull(oldest);
        assertEquals(20, newest.receivedAt());
        assertEquals(0, oldest.receivedAt());
        assertEquals(10, newest.earlierUntil());
        store.evict(11, 0, 11);
        assertEquals(oneCopy, store.retainedBytes());
        assertEquals(budget.usedBytes(), store.retainedBytes());
    }

    @Test
    void sheddingTakesTheEarlierCopiesBeforeAnyChunk() {
        EvidenceShare budget = TestBudgets.share(Long.MAX_VALUE);
        ChunkStore store = new ChunkStore(new MemoryLeases(budget));
        store.store(0, 20, 0, packet(256), -1, 0);
        long oneCopy = store.retainedBytes();
        store.store(0, 20, 0, packet(256), -1, 10);
        store.store(0, 30, 0, packet(256), -1, 10);

        assertEquals(oneCopy, store.shedFarthest(0, 0, 0, -1, 1));

        assertEquals(2, store.size());
        assertEquals(2 * oneCopy, store.retainedBytes());
        assertEquals(budget.usedBytes(), store.retainedBytes());
    }

    @Test
    void aFoldedChangeGoesToTheCopyThatWasShownAtItsTime() {
        ChunkStore store = new ChunkStore(new MemoryLeases(TestBudgets.share(Long.MAX_VALUE)));
        store.store(0, 0, 0, packet(256), -1, 0);
        store.store(0, 0, 0, packet(256), -1, 100);

        store.fold(0, 50, 1, 64, 1, 7);
        store.fold(0, 60, 2, 64, 1, 7);
        store.fold(0, 100, 3, 64, 1, 7);

        StoredChunk newest = onlyChunk(store);
        StoredChunk oldest = newest.earlier();
        assertNotNull(oldest);
        assertEquals(2, oldest.overlay().size());
        assertEquals(1, newest.overlay().size());
    }

    @Test
    void aRespawnIntoTheSameWorldExpiresTheChunksItDoesNotSendAgain() {
        EvidenceShare budget = TestBudgets.share(Long.MAX_VALUE);
        ChunkStore store = new ChunkStore(new MemoryLeases(budget));
        store.store(0, 0, 0, packet(256), -1, 0);
        store.store(0, 1, 0, packet(256), -1, 0);
        store.store(1, 0, 0, packet(256), -1, 0);

        store.unloadAll(0, 10);
        store.store(0, 0, 0, packet(256), -1, 20);
        store.evict(100, 0, 100);

        assertEquals(2, store.size());
        assertEquals(Collections.emptyList(), store.snapshot(MemoryLeases.identitySet()).keySet().stream()
                .filter(key -> BlockPositions.chunkX(key) == 1).toList());
        assertEquals(budget.usedBytes(), store.retainedBytes());
    }

    private static StoredChunk onlyChunk(ChunkStore store) {
        return store.snapshot(MemoryLeases.identitySet()).get(BlockPositions.chunkKey(0, 0, 0));
    }
}
