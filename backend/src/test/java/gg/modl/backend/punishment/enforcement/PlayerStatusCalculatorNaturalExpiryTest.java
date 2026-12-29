package gg.modl.backend.punishment.enforcement;

import static gg.modl.backend.punishment.repository.PunishmentStore.BAN;
import static gg.modl.backend.punishment.repository.PunishmentStore.KICK;
import static gg.modl.backend.punishment.repository.PunishmentStore.NOW;
import static gg.modl.backend.punishment.repository.PunishmentStore.calculatorAt;
import static gg.modl.backend.punishment.repository.PunishmentStore.change;
import static gg.modl.backend.punishment.repository.PunishmentStore.draft;
import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.punishment.data.Punishment;
import gg.modl.backend.punishment.data.PunishmentIssuerKind;
import gg.modl.backend.punishment.data.PunishmentModification;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class PlayerStatusCalculatorNaturalExpiryTest {
    private static final Duration HOUR = Duration.ofHours(1);
    private static final Duration DAY = Duration.ofDays(1);

    private final PlayerStatusCalculator calculator = calculatorAt(NOW);

    @Test
    void aPunishmentIsExpiredOnlyAfterItsLastMoment() {
        assertThat(expired(started(HOUR, HOUR.toMillis()))).isFalse();
        assertThat(calculator.isPunishmentActive(started(HOUR, HOUR.toMillis()))).isTrue();
        assertThat(expired(started(HOUR.plusMillis(1), HOUR.toMillis()))).isTrue();
        assertThat(calculator.isPunishmentActive(started(HOUR.plusMillis(1), HOUR.toMillis()))).isFalse();
    }

    @Test
    void aPunishmentThatNeverStartedDoesNotExpire() {
        assertThat(expired(draft("ID", BAN, HOUR.toMillis(), null, null))).isFalse();
    }

    @Test
    void aKickDoesNotExpire() {
        assertThat(expired(draft("ID", KICK, HOUR.toMillis(), ago(HOUR.multipliedBy(2)), null))).isFalse();
    }

    @ParameterizedTest
    @ValueSource(longs = {-1L, 0L})
    void aPermanentPunishmentDoesNotExpire(long duration) {
        assertThat(expired(started(HOUR.multipliedBy(2), duration))).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"MANUAL_PARDON", "APPEAL_ACCEPT", "SYSTEM_PARDON", "ROLLBACK"})
    void aPunishmentThatWasEndedDoesNotExpireAsWell(String ending) {
        assertThat(expired(started(HOUR.multipliedBy(2), HOUR.toMillis(), change("M1", ending, NOW, null)))).isFalse();
    }

    @Test
    void aDurationChangeCountsFromTheMomentItWasMade() {
        Punishment extended = started(HOUR.multipliedBy(2), HOUR.toMillis(),
            change("M1", "MANUAL_DURATION_CHANGE", ago(HOUR), HOUR.multipliedBy(3).toMillis()));
        Punishment shortened = started(HOUR.multipliedBy(2), DAY.toMillis(),
            change("M1", "MANUAL_DURATION_CHANGE", ago(HOUR), HOUR.dividedBy(2).toMillis()));

        assertThat(expired(extended)).isFalse();
        assertThat(calculator.getEffectiveExpiry(extended)).isEqualTo(NOW.plus(HOUR.multipliedBy(2)));
        assertThat(expired(shortened)).isTrue();
    }

    @Test
    void theLatestDurationChangeMakesAPunishmentPermanent() {
        for (Long permanent : new Long[] {null, -1L}) {
            Punishment changed = started(DAY.multipliedBy(10), DAY.toMillis(),
                change("M1", "MANUAL_DURATION_CHANGE", ago(DAY.multipliedBy(5)), DAY.toMillis()),
                change("M2", "MANUAL_DURATION_CHANGE", ago(HOUR), permanent));

            assertThat(calculator.getEffectiveExpiry(changed)).isNull();
            assertThat(calculator.isPunishmentActive(changed)).isTrue();
        }
    }

    @Test
    void anAppealCanMakeAPunishmentPermanent() {
        assertThat(calculator.getEffectiveExpiry(
            started(HOUR.multipliedBy(2), DAY.toMillis(), change("M1", "APPEAL_DURATION_CHANGE", NOW, null)))).isNull();
    }

    @Test
    void anEntryThatChangesNoDurationLeavesTheExpiryAlone() {
        assertThat(calculator.getEffectiveExpiry(started(HOUR.dividedBy(2), HOUR.toMillis(), change("M1", "NOTE", NOW, 1L))))
            .isEqualTo(NOW.plus(HOUR.dividedBy(2)));
    }

    @Test
    void aPunishmentWithoutDataDoesNotExpire() {
        assertThat(expired(new Punishment("ID", BAN, "Mod", null, PunishmentIssuerKind.STAFF, NOW, ago(HOUR), List.of(), List.of(),
            List.of(), List.of(), null))).isFalse();
    }

    @Test
    void aStatWipeIsDueOnceItsPunishmentExpired() {
        Punishment due = wiping(HOUR.multipliedBy(2));
        Punishment completed = wiping(HOUR.multipliedBy(2));
        completed.data().markStatWipeCompleted(NOW);
        Punishment withoutTheOption = wiping(HOUR.multipliedBy(2));
        withoutTheOption.data().setWipeAfterExpiry(false);

        assertThat(calculator.isStatWipeDue(due)).isTrue();
        assertThat(calculator.isStatWipeDue(completed)).isFalse();
        assertThat(calculator.isStatWipeDue(withoutTheOption)).isFalse();
        assertThat(calculator.isStatWipeDue(wiping(HOUR.dividedBy(2)))).isFalse();
        assertThat(calculator.isStatWipeDue(wiping(HOUR.multipliedBy(2), change("M1", "MANUAL_PARDON", NOW, null)))).isFalse();
    }

    private boolean expired(Punishment punishment) {
        return calculator.isPunishmentNaturallyExpired(punishment);
    }

    private static Punishment wiping(Duration startedAgo, PunishmentModification... modifications) {
        Punishment punishment = started(startedAgo, HOUR.toMillis(), modifications);
        punishment.data().setWipeAfterExpiry(true);
        return punishment;
    }

    private static Punishment started(Duration startedAgo, @Nullable Long duration, PunishmentModification... modifications) {
        Punishment punishment = draft("ID", BAN, duration, ago(startedAgo), null);
        punishment.getModifications().addAll(List.of(modifications));
        return punishment;
    }

    private static Instant ago(Duration duration) {
        return NOW.minus(duration);
    }
}
