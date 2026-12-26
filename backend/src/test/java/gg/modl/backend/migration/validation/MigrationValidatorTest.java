package gg.modl.backend.migration.validation;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class MigrationValidatorTest {
    private static final long LAST_VALUE_READ_AS_SECONDS = 100_000_000_000L;

    private final MigrationValidator validator = new MigrationValidator();

    @Test
    void aDateMayBeTextOrAnEpochNumber() {
        Instant date = Instant.parse("2025-03-01T10:00:00Z");

        assertThat(validator.parseDate("2025-03-01T10:00:00Z")).isEqualTo(date);
        assertThat(validator.parseDate(date.toEpochMilli())).isEqualTo(date);
        assertThat(validator.parseDate(Long.toString(date.getEpochSecond()))).isEqualTo(date);
    }

    @Test
    void anEpochNumberCountsMillisecondsOnlyAboveTheLimit() {
        assertThat(validator.parseDate(LAST_VALUE_READ_AS_SECONDS)).isEqualTo(Instant.ofEpochSecond(LAST_VALUE_READ_AS_SECONDS));
        assertThat(validator.parseDate(LAST_VALUE_READ_AS_SECONDS + 1))
            .isEqualTo(Instant.ofEpochMilli(LAST_VALUE_READ_AS_SECONDS + 1));
    }

    @Test
    void theFirstAndTheLastStorableDateAreAccepted() {
        assertThat(validator.parseDate("0001-01-01T00:00:00Z")).isEqualTo(Instant.parse("0001-01-01T00:00:00Z"));
        assertThat(validator.parseDate("9999-12-31T23:59:59.999Z")).isEqualTo(Instant.parse("9999-12-31T23:59:59.999Z"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"0000-12-31T23:59:59Z", "+10000-01-01T00:00:00Z", "yesterday", ""})
    void aDateOutsideTheBoundsOrUnreadableIsNoDate(String date) {
        assertThat(validator.parseDate(date)).isNull();
    }

    @ParameterizedTest
    @ValueSource(longs = {Long.MIN_VALUE, Long.MAX_VALUE})
    void anEpochNumberOutsideTheBoundsIsNoDate(long epoch) {
        assertThat(validator.parseDate(epoch)).isNull();
    }

    @Test
    void theDeclaredPlayerCountMustBeBetweenOneAndAMillion() {
        assertThat(validator.declaredCountProblem(null)).isEmpty();
        assertThat(validator.declaredCountProblem(1)).isEmpty();
        assertThat(validator.declaredCountProblem(MigrationValidator.MAX_PLAYER_RECORDS)).isEmpty();
        assertThat(validator.declaredCountProblem(0)).isPresent();
        assertThat(validator.declaredCountProblem(MigrationValidator.MAX_PLAYER_RECORDS + 1)).isPresent();
    }
}
