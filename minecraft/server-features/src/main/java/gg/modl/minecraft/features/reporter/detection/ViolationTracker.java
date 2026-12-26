package gg.modl.minecraft.features.reporter.detection;

import gg.modl.minecraft.features.FeatureScheduler;
import gg.modl.minecraft.features.FeatureTask;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;

import static gg.modl.minecraft.core.util.Java8Collections.listOf;

public class ViolationTracker {
    private static final long CLEANUP_INTERVAL_SECONDS = 60L;

    private final ConcurrentHashMap<UUID, PlayerViolations> violations = new ConcurrentHashMap<>();
    private final LongSupplier clock;
    private @Nullable FeatureTask cleanupTask;

    public ViolationTracker(LongSupplier clock) {
        this.clock = clock;
    }

    public void startCleanupTask(FeatureScheduler scheduler) {
        cleanupTask = scheduler.runTimerAsync(
                this::cleanup, CLEANUP_INTERVAL_SECONDS, CLEANUP_INTERVAL_SECONDS, TimeUnit.SECONDS);
    }

    public void stopCleanupTask() {
        FeatureTask task = cleanupTask;
        if (task != null) {
            task.cancel();
            cleanupTask = null;
        }
    }

    public void addViolation(UUID uuid, DetectionSource source, String checkName, String verbose) {
        ViolationRecord violation = new ViolationRecord(source, checkName, verbose, clock.getAsLong());
        violations.compute(uuid, (ignored, known) -> {
            PlayerViolations player = known == null ? new PlayerViolations() : known;
            player.add(violation);
            return player;
        });
    }

    public List<ViolationRecord> getRecords(UUID uuid) {
        PlayerViolations player = violations.get(uuid);
        return player == null ? listOf() : player.records();
    }

    public int getViolationCount(UUID uuid, DetectionSource source, String checkName) {
        PlayerViolations player = violations.get(uuid);
        return player == null ? 0 : player.count(source, checkName, clock.getAsLong());
    }

    public void resetPlayer(UUID uuid) {
        violations.remove(uuid);
    }

    int trackedPlayers() {
        return violations.size();
    }

    private void cleanup() {
        long now = clock.getAsLong();
        for (UUID uuid : violations.keySet()) {
            violations.computeIfPresent(uuid, (ignored, player) -> {
                player.dropExpired(now);
                return player.isEmpty() ? null : player;
            });
        }
    }
}
