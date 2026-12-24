package gg.modl.backend.livemoderation.episode;

import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.livemoderation.ingest.WindowLine;
import gg.modl.backend.screening.settings.ScreeningKind;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class EpisodeTrackerTest {
    private static final Instant START = Instant.parse("2026-12-01T12:00:00Z");
    private static final Duration COOLDOWN = Duration.ofMinutes(5);

    private final EpisodeTracker tracker = new EpisodeTracker();

    @Test
    void signalsAreHeldUntilTheDebounceEndsAndThenGroupedIntoOneEpisode() {
        tracker.offer(signal("p1", 1), START);
        tracker.offer(signal("p1", 2), START.plusSeconds(5));

        assertThat(tracker.due(START.plusSeconds(10), COOLDOWN)).isEmpty();
        assertThat(tracker.due(START.plus(EpisodeTracker.DEBOUNCE), COOLDOWN))
            .singleElement()
            .satisfies(candidate -> {
                assertThat(candidate.signals()).hasSize(2);
                assertThat(candidate.severity()).isEqualTo(2);
            });
    }

    @Test
    void aPlayerInFlightIsNotHandedOutAgainUntilFinished() {
        tracker.offer(signal("p1", 1), START);
        assertThat(tracker.due(START.plus(EpisodeTracker.DEBOUNCE), COOLDOWN)).hasSize(1);

        tracker.offer(signal("p1", 1), START.plusSeconds(30));
        assertThat(tracker.due(START.plusSeconds(60), COOLDOWN)).isEmpty();

        tracker.finished("p1", START.plusSeconds(60), 1);
        tracker.offer(signal("p1", 1), START.plusSeconds(61));
        assertThat(tracker.due(START.plusSeconds(90), COOLDOWN)).isEmpty();
    }

    @Test
    void aMoreSevereEpisodeBreaksThroughTheCooldown() {
        tracker.offer(signal("p1", 1), START);
        tracker.due(START.plus(EpisodeTracker.DEBOUNCE), COOLDOWN);
        tracker.finished("p1", START.plusSeconds(20), 1);

        tracker.offer(signal("p1", 3), START.plusSeconds(30));

        assertThat(tracker.due(START.plusSeconds(60), COOLDOWN)).hasSize(1);
    }

    @Test
    void anEpisodeMayOpenUnlessTheCooldownOutlastsTheDebounce() {
        assertThat(tracker.mayOpenEpisode("p1", 1, START, COOLDOWN)).isTrue();
        tracker.offer(signal("p1", 2), START);
        tracker.due(START.plus(EpisodeTracker.DEBOUNCE), COOLDOWN);
        tracker.finished("p1", START, 2);

        assertThat(tracker.mayOpenEpisode("p1", 2, START.plusSeconds(60), COOLDOWN)).isFalse();
        assertThat(tracker.mayOpenEpisode("p1", 3, START.plusSeconds(60), COOLDOWN)).isTrue();
        assertThat(tracker.mayOpenEpisode("p1", 2, START.plus(COOLDOWN).minus(EpisodeTracker.DEBOUNCE), COOLDOWN)).isTrue();

        tracker.offer(signal("p1", 3), START.plusSeconds(60));
        assertThat(tracker.mayOpenEpisode("p1", 1, START.plusSeconds(61), COOLDOWN)).isTrue();
    }

    @Test
    void recentlyFlaggedListsPlayersEscalatedSinceTheGivenTime() {
        tracker.offer(signal("p1", 1), START);
        tracker.offer(signal("p2", 1), START);
        tracker.due(START.plus(EpisodeTracker.DEBOUNCE), COOLDOWN);
        tracker.finished("p1", START.plusSeconds(20), 1);
        tracker.finished("p2", START.plusSeconds(200), 1);

        assertThat(tracker.recentlyFlaggedUuids(START.plusSeconds(100), 10)).containsExactly("uuid-p2");
    }

    private static LiveSignal signal(String playerId, int severity) {
        return new LiveSignal(playerId, "uuid-" + playerId, "name-" + playerId, "lobby", SignalSource.RULES, ScreeningKind.NONE, "1", null, 1.0, severity,
            new WindowLine(1, playerId, "name-" + playerId, "text", START));
    }
}
