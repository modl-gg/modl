package gg.modl.backend.livemoderation.episode;

import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.livemoderation.ingest.WindowLine;
import gg.modl.backend.livemoderation.settings.LiveAlertKind;
import gg.modl.backend.screening.settings.ScreeningKind;
import java.time.Duration;
import java.time.Instant;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class EpisodeTrackerTest {
    private static final Instant START = Instant.parse("2026-12-01T12:00:00Z");
    private static final Duration COOLDOWN = Duration.ofMinutes(5);
    private static final EpisodePacing NOTHING_OWED = new EpisodePacing(COOLDOWN, playerId -> Set.of());
    private static final EpisodePacing SELF_HARM_OWED = new EpisodePacing(COOLDOWN, playerId -> Set.of(LiveAlertKind.SELF_HARM));

    private final EpisodeTracker tracker = new EpisodeTracker();

    @Test
    void signalsAreHeldUntilTheDebounceEndsAndThenGroupedIntoOneEpisode() {
        tracker.offer(List.of(signal("p1", 1)), START);
        tracker.offer(List.of(signal("p1", 2)), START.plusSeconds(5));

        assertThat(tracker.due(START.plusSeconds(10), NOTHING_OWED).opening()).isEmpty();
        assertThat(tracker.due(START.plus(EpisodeTracker.DEBOUNCE), NOTHING_OWED).opening())
            .singleElement()
            .satisfies(candidate -> {
                assertThat(candidate.signals()).hasSize(2);
                assertThat(candidate.severity()).isEqualTo(2);
            });
    }

    @Test
    void aPlayerInFlightIsNotHandedOutAgainUntilFinished() {
        tracker.offer(List.of(signal("p1", 1)), START);
        assertThat(tracker.due(START.plus(EpisodeTracker.DEBOUNCE), NOTHING_OWED).opening()).hasSize(1);

        tracker.offer(List.of(signal("p1", 1)), START.plusSeconds(30));
        assertThat(tracker.due(START.plusSeconds(60), NOTHING_OWED).opening()).isEmpty();

        tracker.finished("p1", START.plusSeconds(60), 1, true);
        tracker.offer(List.of(signal("p1", 1)), START.plusSeconds(61));
        assertThat(tracker.due(START.plusSeconds(90), NOTHING_OWED).opening()).isEmpty();
    }

    @Test
    void aMoreSevereEpisodeBreaksThroughTheCooldown() {
        tracker.offer(List.of(signal("p1", 1)), START);
        tracker.due(START.plus(EpisodeTracker.DEBOUNCE), NOTHING_OWED);
        tracker.finished("p1", START.plusSeconds(20), 1, true);

        tracker.offer(List.of(signal("p1", 3)), START.plusSeconds(30));

        assertThat(tracker.due(START.plusSeconds(60), NOTHING_OWED).opening()).hasSize(1);
    }

    @Test
    void anEpisodeNobodyJudgedHoldsBackForAMinuteOnly() {
        tracker.offer(List.of(signal("p1", 1)), START);
        tracker.due(START.plus(EpisodeTracker.DEBOUNCE), NOTHING_OWED);
        Instant finished = START.plusSeconds(30);
        tracker.finished("p1", finished, 1, false);
        Instant firstSignalInTime = finished.plus(EpisodeTracker.RETRY_AFTER_NO_ANSWER).minus(EpisodeTracker.DEBOUNCE);

        assertThat(tracker.recentlyFlaggedUuids(START, 10)).containsExactly("uuid-p1");
        assertThat(tracker.mayOpenEpisode("p1", 1, Set.of(), firstSignalInTime.minusMillis(1), NOTHING_OWED)).isFalse();
        assertThat(tracker.mayOpenEpisode("p1", 1, Set.of(), firstSignalInTime, NOTHING_OWED)).isTrue();

        tracker.offer(List.of(signal("p1", 1)), START.plusSeconds(31));

        assertThat(tracker.due(finished.plus(EpisodeTracker.RETRY_AFTER_NO_ANSWER), NOTHING_OWED).opening()).hasSize(1);
    }

    @Test
    void aCooldownShorterThanAMinuteStaysAsItIs() {
        EpisodePacing brief = new EpisodePacing(Duration.ofSeconds(25), playerId -> Set.of());
        tracker.offer(List.of(signal("p1", 1)), START);
        tracker.due(START.plus(EpisodeTracker.DEBOUNCE), brief);
        tracker.finished("p1", START.plusSeconds(20), 1, false);
        tracker.offer(List.of(signal("p1", 1)), START.plusSeconds(21));

        assertThat(tracker.due(START.plusSeconds(45), brief).opening()).hasSize(1);
    }

    @Test
    void aDeferredEpisodeComesBackInFrontOfNewerSignalsWithoutACooldown() {
        tracker.offer(List.of(signal("p1", 2)), START);
        EpisodeCandidate deferred = tracker.due(START.plus(EpisodeTracker.DEBOUNCE), NOTHING_OWED).opening().getFirst();
        tracker.offer(List.of(signal("p1", 1)), START.plusSeconds(21));

        tracker.defer(deferred, START.plusSeconds(25));

        assertThat(tracker.recentlyFlaggedUuids(START, 10)).isEmpty();
        assertThat(tracker.due(START.plusSeconds(25).plus(EpisodeTracker.DEBOUNCE).minusMillis(1), NOTHING_OWED).opening()).isEmpty();
        assertThat(tracker.due(START.plusSeconds(25).plus(EpisodeTracker.DEBOUNCE), NOTHING_OWED).opening()).singleElement()
            .satisfies(candidate -> assertThat(candidate.signals()).extracting(LiveSignal::severity).containsExactly(2, 1));
    }

    @Test
    void anEpisodeMayOpenUnlessTheCooldownOutlastsTheDebounce() {
        assertThat(tracker.mayOpenEpisode("p1", 1, Set.of(), START, NOTHING_OWED)).isTrue();
        tracker.offer(List.of(signal("p1", 2)), START);
        tracker.due(START.plus(EpisodeTracker.DEBOUNCE), NOTHING_OWED);
        tracker.finished("p1", START, 2, true);

        assertThat(tracker.mayOpenEpisode("p1", 2, Set.of(), START.plusSeconds(60), NOTHING_OWED)).isFalse();
        assertThat(tracker.mayOpenEpisode("p1", 3, Set.of(), START.plusSeconds(60), NOTHING_OWED)).isTrue();
        assertThat(tracker.mayOpenEpisode("p1", 2, Set.of(), START.plus(COOLDOWN).minus(EpisodeTracker.DEBOUNCE), NOTHING_OWED)).isTrue();

        tracker.offer(List.of(signal("p1", 3)), START.plusSeconds(60));
        assertThat(tracker.mayOpenEpisode("p1", 1, Set.of(), START.plusSeconds(61), NOTHING_OWED)).isTrue();
    }

    @Test
    void anOwedAlertBreaksThroughTheCooldownOfAMoreSevereEpisode() {
        finishEpisode(3);

        tracker.offer(List.of(selfHarm()), START.plusSeconds(30));

        assertThat(tracker.mayOpenEpisode("p1", 1, Set.of(LiveAlertKind.SELF_HARM), START.plusSeconds(31), SELF_HARM_OWED)).isTrue();
        assertThat(tracker.due(START.plusSeconds(60), SELF_HARM_OWED).opening()).hasSize(1);
    }

    @Test
    void anAlertThatIsNoLongerOwedAndAnotherKindAreHeldBack() {
        finishEpisode(3);
        assertThat(tracker.mayOpenEpisode("p1", 2, Set.of(LiveAlertKind.THREATS), START.plusSeconds(30), SELF_HARM_OWED)).isFalse();

        tracker.offer(List.of(selfHarm()), START.plusSeconds(30));
        DueEpisodes due = tracker.due(START.plusSeconds(60), NOTHING_OWED);

        assertThat(due.opening()).isEmpty();
        assertThat(due.heldBack()).singleElement()
            .satisfies(candidate -> assertThat(candidate.alertKinds()).containsExactly(LiveAlertKind.SELF_HARM));
    }

    @Test
    void aFullEpisodeStillTakesTheFirstSignalOfEachAlertKind() {
        assertThat(tracker.offer(Collections.nCopies(EpisodeTracker.MAX_SIGNALS, signal("p1", 1)), START)).isTrue();

        assertThat(tracker.offer(List.of(signal("p1", 3)), START)).isFalse();
        assertThat(tracker.mayOpenEpisode("p1", 3, Set.of(), START, NOTHING_OWED)).isFalse();
        assertThat(tracker.offer(List.of(selfHarm()), START)).isTrue();
        assertThat(tracker.offer(List.of(selfHarm()), START)).isFalse();

        assertThat(tracker.due(START.plus(EpisodeTracker.DEBOUNCE), NOTHING_OWED).opening()).singleElement().satisfies(candidate -> {
            assertThat(candidate.signals()).hasSize(EpisodeTracker.MAX_SIGNALS + 1);
            assertThat(candidate.alertKinds()).containsExactly(LiveAlertKind.SELF_HARM);
        });
    }

    @Test
    void clearingHandsBackTheSignalsThatNeverOpenedAnEpisode() {
        tracker.offer(List.of(signal("p1", 1)), START);

        assertThat(tracker.clear()).extracting(EpisodeCandidate::playerId).containsExactly("p1");
        assertThat(tracker.due(START.plusSeconds(60), NOTHING_OWED).opening()).isEmpty();
    }

    @Test
    void recentlyFlaggedListsPlayersEscalatedSinceTheGivenTime() {
        tracker.offer(List.of(signal("p1", 1)), START);
        tracker.offer(List.of(signal("p2", 1)), START);
        tracker.due(START.plus(EpisodeTracker.DEBOUNCE), NOTHING_OWED);
        tracker.finished("p1", START.plusSeconds(20), 1, true);
        tracker.finished("p2", START.plusSeconds(200), 1, true);

        assertThat(tracker.recentlyFlaggedUuids(START.plusSeconds(100), 10)).containsExactly("uuid-p2");
    }

    private void finishEpisode(int severity) {
        tracker.offer(List.of(signal("p1", severity)), START);
        tracker.due(START.plus(EpisodeTracker.DEBOUNCE), NOTHING_OWED);
        tracker.finished("p1", START.plus(EpisodeTracker.DEBOUNCE), severity, true);
    }

    private static LiveSignal selfHarm() {
        return new LiveSignal("p1", "uuid-p1", "name-p1", "lobby", SignalSource.SCREENING, ScreeningKind.MODERATION_API, null,
            "self-harm/intent", 0.9, 1, new WindowLine(2, "p1", "name-p1", "text", START));
    }

    private static LiveSignal signal(String playerId, int severity) {
        return new LiveSignal(playerId, "uuid-" + playerId, "name-" + playerId, "lobby", SignalSource.RULES, ScreeningKind.NONE, "1", null, 1.0, severity,
            new WindowLine(1, playerId, "name-" + playerId, "text", START));
    }
}
