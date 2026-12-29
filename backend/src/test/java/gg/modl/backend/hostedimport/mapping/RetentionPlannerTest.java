package gg.modl.backend.hostedimport.mapping;

import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.hostedimport.ImportTestContexts;
import gg.modl.backend.hostedimport.model.RetentionChoice;
import gg.modl.backend.hostedimport.model.RetentionPlan;
import gg.modl.backend.replay.settings.ReplayRetentionSettings;
import gg.modl.backend.retention.settings.DataRetentionSettings;
import java.time.Duration;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class RetentionPlannerTest {
    private static final ReplayRetentionSettings CURRENT_REPLAYS = new ReplayRetentionSettings(true, 10);

    @ParameterizedTest
    @CsvSource({
        "true, 90, 40, true, 90",
        "false, 90, 40, false, 90",
        "false, 5000, 40, false, 365",
        "false, 0, 40, false, 1",
        "true, 5000, 40, true, 365",
        "true, 20, 40, true, 70",
        "true, 40, 40, true, 70",
        "true, 400, 380, false, 365",
        "true, 20, 335, true, 365",
        "true, 20, 336, false, 365"
    })
    void keepingTheHistoryKeepsTheArchivedReplayRetentionWhileItCoversTheOldestReplay(boolean enabled, int days, int oldestReplay,
                                                                                    boolean plannedEnabled, int plannedDays) {
        RetentionPlan plan = plan(RetentionChoice.KEEP_HISTORY, facts(oldestReplay), new ReplayRetentionSettings(enabled, days));

        assertThat(plan.replayRetentionEnabled()).isEqualTo(plannedEnabled);
        assertThat(plan.replayDays()).isEqualTo(plannedDays);
        assertThat(plan.replaysNotKept()).isZero();
    }

    @ParameterizedTest
    @CsvSource({
        "true, 90, true, 90, 0",
        "false, 90, false, 90, 0",
        "true, 5000, true, 365, 0",
        "true, 0, true, 1, 1"
    })
    void theStandardChoiceTakesTheArchivedReplayRetentionWithinItsBounds(boolean enabled, int days, boolean plannedEnabled,
                                                                       int plannedDays, long notKept) {
        RetentionPlan plan = plan(RetentionChoice.STANDARD, facts(40), new ReplayRetentionSettings(enabled, days));

        assertThat(plan.replayRetentionEnabled()).isEqualTo(plannedEnabled);
        assertThat(plan.replayDays()).isEqualTo(plannedDays);
        assertThat(plan.replaysNotKept()).isEqualTo(notKept);
    }

    @Test
    void withoutAnArchivedReplayRetentionTheHistoryDecidesOrTheCurrentSettingStays() {
        RetentionPlan keep = plan(RetentionChoice.KEEP_HISTORY, facts(40), null);
        RetentionPlan standard = plan(RetentionChoice.STANDARD, facts(40), null);

        assertThat(keep.replayDays()).isEqualTo(70);
        assertThat(keep.replaysNotKept()).isZero();
        assertThat(standard.replayDays()).isEqualTo(CURRENT_REPLAYS.getDays());
        assertThat(standard.replaysNotKept()).isEqualTo(1);
    }

    @Test
    void theEstimateCountsEveryCollectionOnceWithTheRowFactorAndOnlyTheRowsThatAreKept() {
        ArchiveIndex.RetentionFacts facts = new ArchiveIndex.RetentionFacts(ages(10, 200), ages(), ages(), ages(), 0, 1_000, 0, 0, 0, 4_000);

        assertThat(plan(RetentionChoice.STANDARD, facts, null).estimatedBytes()).isEqualTo((long) (2.5 * (4_000 + 500)));
        assertThat(plan(RetentionChoice.KEEP_HISTORY, facts, null).estimatedBytes()).isEqualTo((long) (2.5 * (4_000 + 1_000)));
    }

    private static RetentionPlan plan(RetentionChoice choice, ArchiveIndex.RetentionFacts facts, @Nullable ReplayRetentionSettings archived) {
        List<RetentionPlan> plans = RetentionPlanner.plans(facts, DataRetentionSettings.defaults(), CURRENT_REPLAYS, archived);
        return plans.stream().filter(plan -> plan.choice() == choice).findFirst().orElseThrow();
    }

    private static ArchiveIndex.RetentionFacts facts(int oldestReplay) {
        return new ArchiveIndex.RetentionFacts(ages(), ages(), ages(), ages(oldestReplay), 0, 0, 0, 0, 0, 0);
    }

    private static AgeHistogram ages(int... days) {
        AgeHistogram ages = new AgeHistogram(ImportTestContexts.NOW);
        for (int age : days) {
            ages.add(ImportTestContexts.NOW.minus(Duration.ofDays(age)));
        }
        return ages;
    }
}
