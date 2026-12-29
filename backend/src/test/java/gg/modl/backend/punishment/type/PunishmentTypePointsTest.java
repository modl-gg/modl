package gg.modl.backend.punishment.type;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

class PunishmentTypePointsTest {
    @Test
    void aSingleSeverityTypeCountsItsOwnPointsForEverySeverity() {
        PunishmentType type = PunishmentType.builder()
            .singleSeverityPunishment(true).singleSeverityPoints(9).points(new PunishmentPoints(1, 2, 3)).customPoints(5).build();

        assertThat(pointsPerSeverity(type)).containsExactly(9, 9, 9);
    }

    @Test
    void storedSingleSeverityPointsAreIgnoredWhileTheTypeHasSeverities() {
        PunishmentType type = PunishmentType.builder()
            .singleSeverityPunishment(false).singleSeverityPoints(9).points(new PunishmentPoints(1, 2, 3)).customPoints(5).build();

        assertThat(pointsPerSeverity(type)).containsExactly(1, 2, 3);
    }

    @Test
    void aSingleSeverityTypeWithoutItsOwnPointsCountsThePointsPerSeverity() {
        PunishmentType type = PunishmentType.builder()
            .singleSeverityPunishment(true).points(new PunishmentPoints(1, 2, 3)).customPoints(5).build();

        assertThat(pointsPerSeverity(type)).containsExactly(1, 2, 3);
    }

    @Test
    void customPointsCountOnlyWhenNothingElseIsConfigured() {
        assertThat(pointsPerSeverity(PunishmentType.builder().customPoints(5).build())).containsExactly(5, 5, 5);
    }

    @Test
    void zeroIsAConfiguredValueAndNothingConfiguredCountsZero() {
        assertThat(pointsPerSeverity(PunishmentType.builder()
            .singleSeverityPunishment(true).singleSeverityPoints(0).customPoints(5).build())).containsExactly(0, 0, 0);
        assertThat(pointsPerSeverity(PunishmentType.builder()
            .points(new PunishmentPoints(0, 0, 0)).customPoints(5).build())).containsExactly(0, 0, 0);
        assertThat(pointsPerSeverity(PunishmentType.builder().build())).containsExactly(0, 0, 0);
    }

    private static List<Integer> pointsPerSeverity(PunishmentType type) {
        return SeverityLevel.LEVELS.stream().map(type::getPointsForSeverity).toList();
    }
}
