package gg.modl.evidence.budget;

import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

class MemoryLeasesTest {
    private static EvidenceShare share(long bytes) {
        return EvidenceMemoryBudget.unclamped().share(EvidenceKind.REPLAY, bytes);
    }

    @Test
    void bytesALiveHolderFreesWhileASnapshotHoldsThemMoveToTheReservation() {
        EvidenceShare share = share(1000);
        MemoryLeases memory = new MemoryLeases(share);
        Object shared = new Object();
        memory.charge(400);
        Set<Object> pinned = MemoryLeases.identitySet();
        pinned.add(shared);
        MemoryLeases.Lease lease = memory.lease(pinned, 50);
        assertNotNull(lease);

        memory.freeShared(shared, 400);
        assertEquals(0, share.liveBytes());
        assertEquals(450, share.reservedBytes());

        memory.release(lease);
        assertEquals(0, share.usedBytes());
    }

    @Test
    void aSecondSnapshotOfTheSameDataKeepsItCountedUntilBothEnd() {
        EvidenceShare share = share(1000);
        MemoryLeases memory = new MemoryLeases(share);
        Object shared = new Object();
        memory.charge(300);
        Set<Object> first = MemoryLeases.identitySet();
        first.add(shared);
        Set<Object> second = MemoryLeases.identitySet();
        second.add(shared);
        MemoryLeases.Lease one = memory.lease(first, 0);
        MemoryLeases.Lease two = memory.lease(second, 0);
        assertNotNull(one);
        assertNotNull(two);

        memory.freeShared(shared, 300);
        memory.release(one);
        assertEquals(300, share.usedBytes());
        memory.release(two);
        assertEquals(0, share.usedBytes());
    }

    @Test
    void aLeaseBeyondTheShareIsRefused() {
        MemoryLeases memory = new MemoryLeases(share(100));

        assertNull(memory.lease(MemoryLeases.identitySet(), 101));
    }

    @Test
    void releasingALeaseTwiceChangesNothing() {
        EvidenceShare share = share(1000);
        MemoryLeases memory = new MemoryLeases(share);
        MemoryLeases.Lease lease = memory.lease(MemoryLeases.identitySet(), 100);
        assertNotNull(lease);

        memory.release(lease);
        memory.release(lease);

        assertEquals(0, share.reservedBytes());
    }
}
