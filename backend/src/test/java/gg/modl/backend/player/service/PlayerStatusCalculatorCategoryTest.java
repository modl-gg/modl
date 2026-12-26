package gg.modl.backend.player.service;

import static gg.modl.backend.player.PunishmentStore.NOW;
import static gg.modl.backend.player.PunishmentStore.calculatorAt;
import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.player.service.PlayerStatusCalculator.PlayerStatus;
import gg.modl.backend.settings.data.OffenderLevel;
import gg.modl.backend.settings.data.OffenderThresholdSettings;
import gg.modl.backend.settings.data.OffenderThresholdSettings.CategoryThresholds;
import gg.modl.backend.settings.data.PunishmentPoints;
import gg.modl.backend.settings.data.PunishmentType;
import org.junit.jupiter.api.Test;

class PlayerStatusCalculatorCategoryTest {
    private static final OffenderThresholdSettings THRESHOLDS = OffenderThresholdSettings.builder()
        .social(new CategoryThresholds(4, 8, 6))
        .gameplay(new CategoryThresholds(4, 12, 6))
        .build();

    private final PlayerStatusCalculator calculator = calculatorAt(NOW);

    @Test
    void anOffenseCountsOnlyInTheCategoryOfItsType() {
        PlayerStatus before = new PlayerStatus(OffenderLevel.FIRST, OffenderLevel.MEDIUM, 3, 5);

        assertThat(calculator.withPointsOf(before, type("Social"), "severe", THRESHOLDS))
            .isEqualTo(new PlayerStatus(OffenderLevel.HABITUAL, OffenderLevel.MEDIUM, 13, 5));
        assertThat(calculator.withPointsOf(before, type("Gameplay"), null, THRESHOLDS))
            .isEqualTo(new PlayerStatus(OffenderLevel.FIRST, OffenderLevel.MEDIUM, 3, 11));
        assertThat(calculator.withPointsOf(before, type("Administrative"), "severe", THRESHOLDS)).isEqualTo(before);
    }

    private static PunishmentType type(String category) {
        return PunishmentType.builder().ordinal(30).name("Type").category(category).points(new PunishmentPoints(4, 6, 10)).build();
    }
}
