package gg.modl.evidence.budget;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EvidenceShareTest {
    private static final long MIN_HOLDER_BYTES = 2L * 1024 * 1024;

    private static EvidenceShare share(long bytes) {
        return EvidenceMemoryBudget.unclamped().share(EvidenceKind.REPLAY, bytes);
    }

    @Test
    void snapshotReservationsCountAgainstTheLimitUntilReleased() {
        EvidenceShare share = share(1000);
        share.reserve(600);

        assertTrue(share.reserveSnapshot(500));
        assertTrue(share.exceeded());
        assertEquals(1100, share.usedBytes());
        assertFalse(share.reserveSnapshot(501));

        share.releaseSnapshot(500);
        assertFalse(share.exceeded());
        assertEquals(600, share.usedBytes());
    }

    @Test
    void aReservationWithinTheLimitCountsTheLiveBytesToo() {
        EvidenceShare share = share(1000);
        share.reserve(600);

        assertFalse(share.reserveWithinLimit(401));
        assertTrue(share.reserveWithinLimit(400));
        assertFalse(share.exceeded());
        assertFalse(share.reserveWithinLimit(1));
        assertEquals(1000, share.usedBytes());
    }

    @Test
    void aSnapshotLargerThanTheWholeShareIsRefused() {
        EvidenceShare share = share(1000);

        assertFalse(share.reserveSnapshot(1001));
        assertEquals(0, share.reservedBytes());
    }

    @Test
    void holdersAreAdmittedOnlyWhileEachKeepsItsMinimum() {
        EvidenceShare share = share(3 * MIN_HOLDER_BYTES);

        assertTrue(share.admits(3, MIN_HOLDER_BYTES));
        assertFalse(share.admits(4, MIN_HOLDER_BYTES));
        assertTrue(share.reserveSnapshot(MIN_HOLDER_BYTES));
        assertFalse(share.admits(3, MIN_HOLDER_BYTES));
        assertTrue(share.admits(2, MIN_HOLDER_BYTES));
    }

    @Test
    void everyHolderKeepsTheSameFractionOfItsBytes() {
        EvidenceShare share = share(1000);
        share.reserve(2000);

        assertEquals(0.45, share.keepFraction(), 1e-9);

        share.release(1500);
        assertEquals(1.0, share.keepFraction(), 1e-9);
    }

    @Test
    void theKeepFractionOfAnUnboundedShareDoesNotOverflow() {
        EvidenceShare share = share(Long.MAX_VALUE);
        share.reserve(1L << 40);

        assertEquals(1.0, share.keepFraction(), 1e-9);
    }

    @Test
    void aNewRequestChangesTheLimit() {
        EvidenceShare share = share(1000);
        share.request(400);

        assertEquals(400, share.limitBytes());
        assertEquals(400, share.requestedBytes());
    }
}
