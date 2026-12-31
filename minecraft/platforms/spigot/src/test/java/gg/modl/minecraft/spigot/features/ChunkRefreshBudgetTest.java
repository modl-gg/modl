package gg.modl.minecraft.spigot.features;

import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChunkRefreshBudgetTest {
    private final AtomicLong now = new AtomicLong(1_000L);
    private final ChunkRefreshBudget budget = new ChunkRefreshBudget(16, now::get);

    @Test
    void everyRecordingSpendsFromTheSameTick() {
        budget.spend(9);
        assertTrue(budget.open());

        budget.spend(7);
        assertFalse(budget.open());
    }

    @Test
    void anExhaustedBudgetIsFullAgainOneTickLater() {
        budget.spend(16);
        now.addAndGet(ChunkRefreshBudget.TICK_NANOS);

        budget.spend(15);
        assertTrue(budget.open());
        budget.spend(1);
        assertFalse(budget.open());
    }

    @Test
    void aChunkSentToMorePlayersThanATickHoldsIsPaidOffByTheNextOnes() {
        budget.spend(40);

        now.addAndGet(ChunkRefreshBudget.TICK_NANOS);
        assertFalse(budget.open());

        now.addAndGet(ChunkRefreshBudget.TICK_NANOS);
        assertTrue(budget.open());
    }

    @Test
    void quietTicksAreNotSavedUp() {
        now.addAndGet(ChunkRefreshBudget.TICK_NANOS * 100);

        budget.spend(16);

        assertFalse(budget.open());
    }

    @Test
    void ticksThatComeALittleEarlyOrLateKeepTheRate() {
        int spent = 0;
        for (int tick = 0; tick < 1_000; tick++) {
            now.addAndGet(ChunkRefreshBudget.TICK_NANOS + (tick % 2 == 0 ? -1_000_000L : 1_000_000L));
            while (budget.open()) {
                budget.spend(1);
                spent++;
            }
        }

        assertTrue(spent > 15_000 && spent <= 16_016, "spent " + spent);
    }
}
