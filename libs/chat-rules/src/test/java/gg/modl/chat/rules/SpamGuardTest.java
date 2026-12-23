package gg.modl.chat.rules;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

class SpamGuardTest {
    @Test
    void keepsOneHistoryPerSpeaker() {
        SpamGuard guard = new SpamGuard();
        UUID speaker = UUID.randomUUID();

        assertSame(guard.historyOf(speaker), guard.historyOf(speaker));
        assertNotSame(guard.historyOf(speaker), guard.historyOf(UUID.randomUUID()));
    }

    @Test
    void dropsTheLeastRecentlyActiveSpeakerAtCapacity() {
        SpamGuard guard = new SpamGuard(2);
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        SpeakerHistory firstHistory = guard.historyOf(first);
        SpeakerHistory secondHistory = guard.historyOf(second);

        guard.historyOf(first);
        guard.historyOf(UUID.randomUUID());

        assertEquals(2, guard.size());
        assertSame(firstHistory, guard.historyOf(first));
        assertNotSame(secondHistory, guard.historyOf(second));
    }

    @Test
    void forgetsASpeaker() {
        SpamGuard guard = new SpamGuard();
        UUID speaker = UUID.randomUUID();
        SpeakerHistory history = guard.historyOf(speaker);

        guard.forget(speaker);

        assertEquals(0, guard.size());
        assertNotSame(history, guard.historyOf(speaker));
    }

    @Test
    void refusesAnEmptyCapacity() {
        assertThrows(IllegalArgumentException.class, () -> new SpamGuard(0));
    }

    @Test
    void aHistoryHoldsABoundedWindow() {
        SpeakerHistory history = new SpeakerHistory();
        SpamWindows windows = new SpamWindows(Long.MAX_VALUE / 2, Long.MAX_VALUE / 2, SpamWindows.OFF);
        SpamCounts counts = SpamCounts.SINGLE;

        for (int i = 0; i < 100; i++) {
            counts = history.record(i, MessageHash.of("same"), SimilaritySketch.NONE, windows);
        }

        assertEquals(SpeakerHistory.TIMESTAMPS + 1, counts.messages());
        assertEquals(SpeakerHistory.MESSAGES + 1, counts.repetitions());
        assertEquals(1, counts.similar());
    }
}
