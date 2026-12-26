package gg.modl.minecraft.features.reporter.detection;

import gg.modl.minecraft.features.FakeFeatureScheduler;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ViolationTrackerTest {
    private static final DetectionSource SOURCE = DetectionSource.named("GrimAC");
    private static final long WINDOW_MS = TimeUnit.MINUTES.toMillis(ViolationWindow.MINUTES);

    private final UUID player = UUID.randomUUID();
    private final FakeFeatureScheduler scheduler = FakeFeatureScheduler.inline();
    private long now = TimeUnit.DAYS.toMillis(20_000);
    private final ViolationTracker tracker = new ViolationTracker(() -> now);

    @Test
    void theCountIsNotLimitedByTheListedRecords() {
        flag("Speed", 300);

        assertEquals(300, count("Speed"));
        assertEquals(PlayerViolations.MAX_RECORDS, tracker.getRecords(player).size());
    }

    @Test
    void aQuietCheckKeepsItsCountBesideANoisyOne() {
        flag("Reach", 3);
        flag("Speed", 1_000);

        assertEquals(3, count("Reach"));
    }

    @Test
    void checksAreCountedPerSourceAndWithoutCase() {
        flag("Speed", 2);
        tracker.addViolation(player, SOURCE, "SPEED", "verbose");
        tracker.addViolation(player, DetectionSource.named("Vulcan"), "Speed", "verbose");

        assertEquals(3, count("speed"));
        assertEquals(1, tracker.getViolationCount(player, DetectionSource.named("vulcan"), "Speed"));
    }

    @Test
    void violationsLeaveTheCountAfterTenMinutes() {
        flag("Speed", 4);
        now += WINDOW_MS / 2;
        flag("Speed", 2);
        assertEquals(6, count("Speed"));

        now += WINDOW_MS / 2;
        assertEquals(2, count("Speed"));

        now += WINDOW_MS / 2;
        assertEquals(0, count("Speed"));
    }

    @Test
    void theCleanupForgetsPlayersWithoutRecentViolationsAndKeepsTheOthers() {
        UUID recent = UUID.randomUUID();
        tracker.startCleanupTask(scheduler);
        flag("Speed", 1);
        now += WINDOW_MS;
        tracker.addViolation(recent, SOURCE, "Speed", "fresh");

        scheduler.runTimers();

        assertEquals(1, tracker.trackedPlayers());
        assertTrue(tracker.getRecords(player).isEmpty());
        List<ViolationRecord> kept = tracker.getRecords(recent);
        assertEquals(1, kept.size());
        assertEquals("fresh", kept.get(0).getVerbose());
    }

    @Test
    void theChecksOfAPlayerAreBoundedAndTheLongestUnusedLeavesFirst() {
        flag("first", 1);
        flag("second", 1);
        for (int check = 0; check < PlayerViolations.MAX_CHECKS - 2; check++) flag("check-" + check, 1);
        flag("first", 1);

        flag("one more", 1);

        assertEquals(2, count("first"));
        assertEquals(0, count("second"));
        assertEquals(1, count("one more"));
    }

    @Test
    void aResetForgetsThePlayer() {
        flag("Speed", 5);

        tracker.resetPlayer(player);

        assertEquals(0, count("Speed"));
        assertTrue(tracker.getRecords(player).isEmpty());
    }

    private void flag(String check, int times) {
        for (int flag = 0; flag < times; flag++) tracker.addViolation(player, SOURCE, check, "verbose");
    }

    private int count(String check) {
        return tracker.getViolationCount(player, SOURCE, check);
    }
}
