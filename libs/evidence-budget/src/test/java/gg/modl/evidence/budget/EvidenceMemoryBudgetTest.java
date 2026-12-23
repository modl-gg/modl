package gg.modl.evidence.budget;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EvidenceMemoryBudgetTest {
    private static final long MIB = 1024L * 1024;

    @Test
    void sharesThatFitTheClampGetWhatTheyAsked() {
        EvidenceMemoryBudget budget = EvidenceMemoryBudget.forHeap(1024 * MIB);
        EvidenceShare replay = budget.share(EvidenceKind.REPLAY, 64 * MIB);
        EvidenceShare voice = budget.share(EvidenceKind.VOICE, 32 * MIB);

        assertEquals(256 * MIB, budget.clampBytes());
        assertEquals(64 * MIB, replay.limitBytes());
        assertEquals(32 * MIB, voice.limitBytes());
        assertFalse(replay.clamped());
        assertFalse(voice.clamped());
    }

    @Test
    void sharesTogetherNeverExceedAQuarterOfTheHeap() {
        EvidenceMemoryBudget budget = EvidenceMemoryBudget.forHeap(256 * MIB);
        EvidenceShare replay = budget.share(EvidenceKind.REPLAY, 96 * MIB);
        EvidenceShare voice = budget.share(EvidenceKind.VOICE, 32 * MIB);

        assertEquals(48 * MIB, replay.limitBytes());
        assertEquals(16 * MIB, voice.limitBytes());
        assertTrue(budget.grantedBytes() <= budget.clampBytes());
        assertTrue(replay.clamped());
        assertTrue(voice.clamped());
    }

    @Test
    void aShareThatAsksForLessGivesTheOtherItsWholeRequest() {
        EvidenceMemoryBudget budget = EvidenceMemoryBudget.forHeap(256 * MIB);
        EvidenceShare replay = budget.share(EvidenceKind.REPLAY, 64 * MIB);
        EvidenceShare voice = budget.share(EvidenceKind.VOICE, 32 * MIB);

        replay.request(0);

        assertEquals(0, replay.limitBytes());
        assertEquals(32 * MIB, voice.limitBytes());
        assertFalse(voice.clamped());
    }

    @Test
    void askingForTheSameKindAgainReturnsItsShareWithTheNewRequest() {
        EvidenceMemoryBudget budget = EvidenceMemoryBudget.forHeap(1024 * MIB);
        EvidenceShare first = budget.share(EvidenceKind.VOICE, 32 * MIB);
        EvidenceShare second = budget.share(EvidenceKind.VOICE, 8 * MIB);

        assertSame(first, second);
        assertEquals(8 * MIB, first.limitBytes());
    }

    @Test
    void anUnclampedBudgetGrantsEveryRequest() {
        EvidenceMemoryBudget budget = EvidenceMemoryBudget.unclamped();
        EvidenceShare replay = budget.share(EvidenceKind.REPLAY, Long.MAX_VALUE);
        EvidenceShare voice = budget.share(EvidenceKind.VOICE, 32 * MIB);

        assertEquals(Long.MAX_VALUE, budget.grantedBytes());
        assertEquals(32 * MIB, voice.limitBytes());
        assertTrue(replay.limitBytes() > 0);
    }
}
