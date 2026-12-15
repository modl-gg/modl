package gg.modl.update;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class AttemptClockTest {
    private static final Instant START = Instant.parse("2026-12-01T12:00:00Z");

    @Test
    void anAttemptWithoutHeartbeatGetsTheStartBudget() {
        assertEquals(START.plusSeconds(AttemptClock.START_BUDGET_SECONDS), AttemptClock.deadline(START, null));
        assertFalse(AttemptClock.stalled(START, null, START.plus(Duration.ofMinutes(14))));
        assertTrue(AttemptClock.stalled(START, null, START.plus(Duration.ofMinutes(16))));
    }

    @Test
    void aHeartbeatExtendsTheDeadlineByTheBudgetItAsks() {
        Heartbeat restoring = Heartbeat.at(START.plus(Duration.ofMinutes(20)), 600);

        assertEquals(START.plus(Duration.ofMinutes(30)), AttemptClock.deadline(START, restoring));
        assertFalse(AttemptClock.stalled(START, restoring, START.plus(Duration.ofMinutes(29))));
    }

    @Test
    void aHeartbeatFromAnEarlierAttemptIsIgnored() {
        Heartbeat earlier = Heartbeat.at(START.minus(Duration.ofMinutes(1)), 3600);

        assertEquals(START.plusSeconds(AttemptClock.START_BUDGET_SECONDS), AttemptClock.deadline(START, earlier));
    }

    @Test
    void theBudgetIsCapped() {
        assertEquals(3600, Heartbeat.at(START, Long.MAX_VALUE).budgetSeconds());
        assertEquals(1, Heartbeat.at(START, -5).budgetSeconds());
    }
}
