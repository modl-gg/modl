package gg.modl.backend.infrastructure.util;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import org.junit.jupiter.api.Test;

class EditStampTest {
    private static final Instant STORED = Instant.parse("2026-01-01T00:00:00.500Z");

    @Test
    void anEditIsStampedWithTheCurrentTime() {
        Instant now = STORED.plusSeconds(60);

        assertThat(EditStamp.after(STORED, now)).isEqualTo(now);
    }

    @Test
    void theStampMovesForwardWithinTheSameMillisecondAndWhenTheClockWasSetBack() {
        assertThat(EditStamp.after(STORED, STORED)).isEqualTo(STORED.plusMillis(1));
        assertThat(EditStamp.after(STORED, STORED.plusNanos(400_000))).isEqualTo(STORED.plusMillis(1));
        assertThat(EditStamp.after(STORED, STORED.minusSeconds(60))).isEqualTo(STORED.plusMillis(1));
    }

    @Test
    void onlyAnEditOfTheStoredVersionMatches() {
        assertThat(EditStamp.matches(STORED, STORED.toEpochMilli())).isTrue();
        assertThat(EditStamp.matches(STORED, STORED.toEpochMilli() - 1)).isFalse();
        assertThat(EditStamp.matches(STORED, EditStamp.after(STORED, STORED).toEpochMilli())).isFalse();
    }

    @Test
    void anEditWithoutAnExpectedVersionAlwaysMatches() {
        assertThat(EditStamp.matches(STORED, null)).isTrue();
    }
}
