package gg.modl.minecraft.spigot.features;

import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ChunkRefreshBudgetTest {
    private static final int PER_PLAYER = 9;

    private final AtomicLong now = new AtomicLong(1_000L);
    private final ChunkRefreshBudget budget = new ChunkRefreshBudget(16, now::get);

    @Test
    void theFirstRecordingGetsItsWholeShareAndTheNextOneWhatIsLeft() {
        assertEquals(9, budget.allowance(PER_PLAYER));
        assertEquals(7, budget.allowance(PER_PLAYER));
        assertEquals(0, budget.allowance(PER_PLAYER));
    }

    @Test
    void anExhaustedBudgetIsFullAgainInTheNextWindow() {
        budget.allowance(16);

        now.addAndGet(ChunkRefreshBudget.WINDOW_NANOS - 1);
        assertEquals(0, budget.allowance(1));

        now.incrementAndGet();
        assertEquals(9, budget.allowance(PER_PLAYER));
    }

    @Test
    void askingForLessLeavesTheRestToOthers() {
        assertEquals(2, budget.allowance(2));
        assertEquals(14, budget.allowance(20));
    }
}
