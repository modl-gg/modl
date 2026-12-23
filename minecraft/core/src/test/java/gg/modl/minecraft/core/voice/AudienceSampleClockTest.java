package gg.modl.minecraft.core.voice;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AudienceSampleClockTest {
    private final AudienceSampleClock clock = new AudienceSampleClock();
    private final UUID speaker = UUID.randomUUID();

    @Test
    void aSpeakerIsSampledAtMostOncePerIntervalWhileNothingChanges() {
        assertTrue(clock.due(speaker, 0, false, "proximity"));
        assertFalse(clock.due(speaker, AudienceSampleClock.INTERVAL_MILLIS - 1, false, "proximity"));
        assertTrue(clock.due(speaker, AudienceSampleClock.INTERVAL_MILLIS, false, "proximity"));
    }

    @Test
    void whisperingOrAnotherGroupIsSampledAtOnce() {
        clock.due(speaker, 0, false, "proximity");

        assertTrue(clock.due(speaker, 1, true, "proximity"));
        assertTrue(clock.due(speaker, 2, true, "group"));
    }

    @Test
    void aForgottenSpeakerIsSampledAgainAtOnce() {
        clock.due(speaker, 0, false, "proximity");

        clock.forget(speaker);

        assertTrue(clock.due(speaker, 1, false, "proximity"));
    }
}
