package gg.modl.backend.punishment.enforcement;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class OffenderLevelTest {
    @Test
    void everyLevelKeepsTheNamesAlreadyStoredAndSent() {
        assertThat(Arrays.stream(OffenderLevel.values()).map(OffenderLevel::storedName))
            .containsExactly("first", "medium", "habitual");
        assertThat(Arrays.stream(OffenderLevel.values()).map(OffenderLevel::statusName))
            .containsExactly("low", "medium", "habitual");
        assertThat(Arrays.stream(OffenderLevel.values()).map(OffenderLevel::displayName))
            .containsExactly("Low", "Medium", "Habitual");
    }

    @ParameterizedTest
    @CsvSource({"first,FIRST", "low,FIRST", "Low,FIRST", "FIRST,FIRST", "medium,MEDIUM", "Medium,MEDIUM",
        "habitual,HABITUAL", "HABITUAL,HABITUAL"})
    void bothSpellingsParseInAnyCase(String text, OffenderLevel expected) {
        assertThat(OffenderLevel.parse(text)).contains(expected);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "high", "habitual "})
    void anythingElseIsNoLevel(String text) {
        assertThat(OffenderLevel.parse(text)).isEmpty();
    }

    @Test
    void aValueThatIsNotTextIsNoLevel() {
        assertThat(OffenderLevel.parse(1)).isEmpty();
        assertThat(OffenderLevel.parse(null)).isEmpty();
    }

    @Test
    void theLadderClimbsAtEachThreshold() {
        OffenderThresholdSettings.CategoryThresholds thresholds = new OffenderThresholdSettings.CategoryThresholds(4, 8);

        assertThat(thresholds.levelFor(3)).isEqualTo(OffenderLevel.FIRST);
        assertThat(thresholds.levelFor(4)).isEqualTo(OffenderLevel.MEDIUM);
        assertThat(thresholds.levelFor(7)).isEqualTo(OffenderLevel.MEDIUM);
        assertThat(thresholds.levelFor(8)).isEqualTo(OffenderLevel.HABITUAL);
    }

    @Test
    void eachCategoryUsesItsOwnLadder() {
        OffenderThresholdSettings settings = OffenderThresholdSettings.builder()
            .social(new OffenderThresholdSettings.CategoryThresholds(2, 3))
            .gameplay(new OffenderThresholdSettings.CategoryThresholds(5, 10))
            .build();

        assertThat(settings.levelFor(3, true)).isEqualTo(OffenderLevel.HABITUAL);
        assertThat(settings.levelFor(3, false)).isEqualTo(OffenderLevel.FIRST);
    }
}
