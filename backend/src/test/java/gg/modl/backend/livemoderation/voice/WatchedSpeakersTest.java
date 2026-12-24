package gg.modl.backend.livemoderation.voice;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import gg.modl.backend.livemoderation.episode.EpisodeTracker;
import gg.modl.backend.livemoderation.repository.LiveWatchRepository;
import gg.modl.backend.livemoderation.repository.LiveWatchRow;
import gg.modl.backend.livemoderation.repository.WatchCriteriaRepository;
import gg.modl.backend.livemoderation.settings.LiveModerationSettings;
import gg.modl.backend.livemoderation.settings.LiveVoiceMode;
import gg.modl.backend.livemoderation.settings.LiveVoiceReadiness;
import gg.modl.backend.livemoderation.settings.LiveVoiceScope;
import gg.modl.backend.network.NetworkWatchLists;
import gg.modl.backend.support.ImmediateUnitOfWork;
import gg.modl.backend.support.MutableClock;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class WatchedSpeakersTest {
    private static final String LISTED = "00000000-0000-4000-8000-00000000000a";
    private static final String FLAGGED = "00000000-0000-4000-8000-00000000000b";
    private static final String REPORTED = "00000000-0000-4000-8000-00000000000c";
    private static final String MUTED = "00000000-0000-4000-8000-00000000000d";
    private static final String NEW_PLAYER = "00000000-0000-4000-8000-00000000000e";
    private static final LiveModerationSettings OBSERVE = LiveVoiceFixtures.settings(LiveVoiceMode.OBSERVE);

    private final MutableClock clock = new MutableClock(LiveVoiceFixtures.NOW);
    private final LiveWatchRepository watchList = mock(LiveWatchRepository.class);
    private final WatchCriteriaRepository criteria = mock(WatchCriteriaRepository.class);
    private final EpisodeTracker chatEpisodes = mock(EpisodeTracker.class);
    private final NetworkWatchLists network = mock(NetworkWatchLists.class);
    private final LiveVoiceCoverage coverage = mock(LiveVoiceCoverage.class);
    private final LiveVoiceReadiness readiness = mock(LiveVoiceReadiness.class);
    private final WatchedSpeakers speakers = new WatchedSpeakers(watchList, criteria, chatEpisodes, network, coverage, readiness,
        new ImmediateUnitOfWork(), clock);

    @BeforeEach
    void setUp() {
        when(coverage.effective()).thenReturn(LiveVoiceScope.WATCHED);
        when(network.hosts(anyString())).thenReturn(true);
        when(watchList.findActive(any(), anyInt())).thenReturn(List.of(new LiveWatchRow("p1", LISTED.toUpperCase(Locale.ROOT), "reason",
            "staff", LiveVoiceFixtures.NOW, LiveVoiceFixtures.NOW.plusSeconds(60))));
        when(chatEpisodes.recentlyFlaggedUuids(any(), anyInt())).thenReturn(List.of(FLAGGED));
        when(criteria.findRepeatedlyReported(any(), eq(2), anyInt())).thenReturn(List.of(REPORTED, LISTED));
        when(criteria.findRecentlyMuted(any(), any(), anyInt())).thenReturn(List.of(MUTED));
        when(criteria.findNewPlayers(any(), anyInt())).thenReturn(List.of(NEW_PLAYER));
    }

    @Test
    void theCriteriaAreFollowedInOrderAndNewAccountsAreOffByDefault() {
        assertThat(speakers.refresh(OBSERVE)).containsExactly(LISTED, FLAGGED, REPORTED, MUTED);
        verify(criteria, never()).findNewPlayers(any(), anyInt());
        assertThat(speakers.mayBeHeard(LISTED)).isTrue();
        assertThat(speakers.mayBeHeard(NEW_PLAYER)).isFalse();
    }

    @Test
    void onlyOnlinePlayersAreWatchedAndAtMost512() {
        when(network.hosts(LISTED)).thenReturn(false);
        when(criteria.findRecentlyMuted(any(), any(), anyInt())).thenReturn(IntStream.range(0, 600)
            .mapToObj(index -> String.format(Locale.ROOT, "00000000-0000-4000-8000-1%011d", index)).toList());

        assertThat(speakers.refresh(OBSERVE)).hasSize(WatchedSpeakers.MAX_WATCHED).doesNotContain(LISTED).startsWith(FLAGGED);
    }

    @Test
    void aPlayerWhoLeavesTheListIsHeardForTwoMoreMinutes() {
        speakers.refresh(OBSERVE);
        when(chatEpisodes.recentlyFlaggedUuids(any(), anyInt())).thenReturn(List.of());
        clock.advance(Duration.ofSeconds(10));
        assertThat(speakers.refresh(OBSERVE)).doesNotContain(FLAGGED);
        assertThat(speakers.mayBeHeard(FLAGGED)).isTrue();

        clock.advance(WatchedSpeakers.GRACE);

        assertThat(speakers.mayBeHeard(FLAGGED)).isFalse();
    }

    @Test
    void theStoredCriteriaAreReadAtMostOnceAMinute() {
        speakers.refresh(OBSERVE);
        clock.advance(Duration.ofSeconds(30));
        speakers.refresh(OBSERVE);
        verify(criteria, times(1)).findRecentlyMuted(any(), any(), anyInt());

        clock.advance(Duration.ofSeconds(31));
        speakers.refresh(OBSERVE);
        verify(criteria, times(2)).findRecentlyMuted(any(), any(), anyInt());
    }

    @Test
    void nobodyIsWatchedOnceLiveVoiceIsOff() {
        speakers.refresh(OBSERVE);

        assertThat(speakers.refresh(LiveVoiceFixtures.settings(LiveVoiceMode.OFF))).isEmpty();
        assertThat(speakers.mayBeHeard(LISTED)).isFalse();
    }

    @Test
    void everyoneIsHeardOnlyWhileTheProviderIsKnownToBeLocal() {
        when(coverage.effective()).thenReturn(LiveVoiceScope.EVERYONE);
        assertThat(speakers.mayBeHeard(NEW_PLAYER)).isFalse();

        when(readiness.transcribesLocally()).thenReturn(true);
        assertThat(speakers.mayBeHeard(NEW_PLAYER)).isTrue();
    }
}
