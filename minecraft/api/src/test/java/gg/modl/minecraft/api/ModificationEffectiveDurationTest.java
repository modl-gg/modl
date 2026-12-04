package gg.modl.minecraft.api;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Arrays;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class ModificationEffectiveDurationTest {
    private static final long ONE_HOUR = 3_600_000L;
    private static final long ONE_DAY = 24L * ONE_HOUR;

    @Test
    void withoutChangesTheRecordedDurationApplies() {
        assertEquals(ONE_DAY, Modification.effectiveDuration(Collections.emptyList(), ONE_DAY));
        assertNull(Modification.effectiveDuration(Collections.emptyList(), null));
    }

    @Test
    void oneDurationChangeReplacesTheRecordedDuration() {
        assertEquals(ONE_HOUR, Modification.effectiveDuration(
                Collections.singletonList(change(Modification.Type.MANUAL_DURATION_CHANGE, ONE_HOUR)), ONE_DAY));
    }

    @Test
    void theLastOfSeveralDurationChangesWins() {
        assertEquals(2L * ONE_HOUR, Modification.effectiveDuration(Arrays.asList(
                change(Modification.Type.MANUAL_DURATION_CHANGE, ONE_HOUR),
                change(Modification.Type.APPEAL_DURATION_CHANGE, 2L * ONE_HOUR),
                change(Modification.Type.APPEAL_REJECT, 3L * ONE_HOUR)), ONE_DAY));
    }

    @Test
    void nonPositiveDurationsArePermanent() {
        assertNull(Modification.effectiveDuration(Collections.emptyList(), 0L));
        assertNull(Modification.effectiveDuration(Collections.emptyList(), -1L));
        assertNull(Modification.effectiveDuration(
                Collections.singletonList(change(Modification.Type.MANUAL_DURATION_CHANGE, 0L)), ONE_DAY));
        assertNull(Modification.effectiveDuration(
                Collections.singletonList(change(Modification.Type.APPEAL_DURATION_CHANGE, null)), ONE_DAY));
    }

    @Test
    void modificationsWithoutAKnownTypeAreIgnored() {
        assertEquals(ONE_DAY, Modification.effectiveDuration(
                Collections.singletonList(new Modification(null, "Admin", Instant.now(), ONE_HOUR)), ONE_DAY));
    }

    private static Modification change(Modification.Type type, Long effectiveDuration) {
        return new Modification(type, "Admin", Instant.now(), effectiveDuration);
    }
}
