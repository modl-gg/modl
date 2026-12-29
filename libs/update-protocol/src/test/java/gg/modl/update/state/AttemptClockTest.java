package gg.modl.update.state;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

class AttemptClockTest {
    private static final Instant START = Instant.parse("2026-12-01T12:00:00Z");
    private static final AttemptClock SERVER = AttemptClock.SERVER_PROCESS;

    @Test
    void anAttemptWithoutHeartbeatGetsTheStartBudget() {
        assertEquals(START.plusSeconds(AttemptClock.SERVER_PROCESS_IDLE_SECONDS), SERVER.deadline(START, null));
        assertFalse(SERVER.stalled(START, null, START.plus(Duration.ofMinutes(14))));
        assertTrue(SERVER.stalled(START, null, START.plus(Duration.ofMinutes(16))));
    }

    @Test
    void aHeartbeatExtendsTheDeadlineByTheBudgetItAsks() {
        Heartbeat restoring = Heartbeat.at(START.plus(Duration.ofMinutes(20)), 1800);

        assertEquals(START.plus(Duration.ofMinutes(50)), SERVER.deadline(START, restoring));
        assertFalse(SERVER.stalled(START, restoring, START.plus(Duration.ofMinutes(49))));
    }

    @Test
    void aHeartbeatAskingLessThanTheFloorStillGetsTheFloorFromItsOwnMoment() {
        Heartbeat late = Heartbeat.at(START.plus(Duration.ofMinutes(14)), 10);

        assertEquals(START.plus(Duration.ofMinutes(29)), SERVER.deadline(START, late));
    }

    @Test
    void aHeartbeatFromAnEarlierAttemptIsIgnored() {
        Heartbeat earlier = Heartbeat.at(START.minus(Duration.ofMinutes(1)), 3600);

        assertEquals(START.plusSeconds(AttemptClock.SERVER_PROCESS_IDLE_SECONDS), SERVER.deadline(START, earlier));
    }

    @Test
    void theEmbeddedHostJudgesIdleTimeByTheSameRule() {
        AttemptClock embedded = AttemptClock.EMBEDDED;

        assertEquals(AttemptClock.EMBEDDED_IDLE_SECONDS, embedded.windowSeconds(0));
        assertEquals(600, embedded.windowSeconds(600));
        assertFalse(embedded.stalled(TimeUnit.SECONDS.toMillis(AttemptClock.EMBEDDED_IDLE_SECONDS) - 1, 0));
        assertTrue(embedded.stalled(TimeUnit.SECONDS.toMillis(AttemptClock.EMBEDDED_IDLE_SECONDS), 0));
        Heartbeat beat = Heartbeat.at(START, 600);
        assertEquals(embedded.stalled(TimeUnit.SECONDS.toMillis(599), 600), embedded.stalled(START, beat, START.plusSeconds(599)));
        assertEquals(embedded.stalled(TimeUnit.SECONDS.toMillis(600), 600), embedded.stalled(START, beat, START.plusSeconds(600)));
    }

    @Test
    void theBudgetIsCapped() {
        assertEquals(3600, Heartbeat.at(START, Long.MAX_VALUE).budgetSeconds());
        assertEquals(1, Heartbeat.at(START, -5).budgetSeconds());
        assertEquals(Heartbeat.MAX_BUDGET_SECONDS, AttemptClock.EMBEDDED.windowSeconds(Long.MAX_VALUE));
    }
}
