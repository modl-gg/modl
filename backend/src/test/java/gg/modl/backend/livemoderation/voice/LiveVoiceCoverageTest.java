package gg.modl.backend.livemoderation.voice;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import gg.modl.backend.livemoderation.LiveModerationNotices;
import gg.modl.backend.livemoderation.settings.LiveModerationSettings;
import gg.modl.backend.livemoderation.settings.LiveRuleDocument;
import gg.modl.backend.livemoderation.settings.LiveVoiceMode;
import gg.modl.backend.livemoderation.settings.LiveVoiceReadiness;
import gg.modl.backend.livemoderation.settings.LiveVoiceScope;
import gg.modl.backend.serverkey.ServerKeyScope;
import gg.modl.backend.support.MutableClock;
import java.time.Duration;
import org.junit.jupiter.api.Test;

class LiveVoiceCoverageTest {
    private static final LiveModerationSettings EVERYONE =
        LiveVoiceFixtures.settings(LiveVoiceMode.OBSERVE, LiveVoiceScope.EVERYONE, LiveRuleDocument.DEFAULTS);

    private final MutableClock clock = new MutableClock(LiveVoiceFixtures.NOW);
    private final LiveVoiceReadiness readiness = mock(LiveVoiceReadiness.class);
    private final SegmentQueue queue = new SegmentQueue(1 << 20);
    private final LiveModerationNotices notices = mock(LiveModerationNotices.class);
    private final LiveVoiceCoverage coverage = new LiveVoiceCoverage(readiness, queue, notices, clock);

    @Test
    void everyoneIsHeardOnlyWhileTranscriptionIsLocalAtThisMoment() {
        assertThat(coverage.refresh(EVERYONE)).isEqualTo(LiveVoiceScope.WATCHED);

        when(readiness.everyoneAllowed()).thenReturn(true);
        assertThat(coverage.refresh(EVERYONE)).isEqualTo(LiveVoiceScope.EVERYONE);
        assertThat(coverage.refresh(LiveVoiceFixtures.settings(LiveVoiceMode.OBSERVE))).isEqualTo(LiveVoiceScope.WATCHED);

        when(readiness.everyoneAllowed()).thenReturn(false);
        assertThat(coverage.refresh(EVERYONE)).isEqualTo(LiveVoiceScope.WATCHED);
        verify(notices, never()).voiceBehind();
    }

    @Test
    void aBacklogFallsBackToWatchedPlayersUntilTranscriptionKeptUpForFiveMinutes() {
        when(readiness.everyoneAllowed()).thenReturn(true);
        queue.offer(LiveVoiceFixtures.segment(ServerKeyScope.FULL, clock.instant()));
        clock.advance(LiveVoiceCoverage.BACKLOG_LIMIT);
        assertThat(coverage.refresh(EVERYONE)).isEqualTo(LiveVoiceScope.EVERYONE);

        clock.advance(Duration.ofSeconds(1));
        assertThat(coverage.refresh(EVERYONE)).isEqualTo(LiveVoiceScope.WATCHED);
        verify(notices).voiceBehind();

        clock.advance(LiveVoiceCoverage.RECOVERY);
        assertThat(coverage.refresh(EVERYONE)).isEqualTo(LiveVoiceScope.WATCHED);

        queue.clear();
        assertThat(coverage.refresh(EVERYONE)).isEqualTo(LiveVoiceScope.WATCHED);

        clock.advance(LiveVoiceCoverage.RECOVERY);
        assertThat(coverage.refresh(EVERYONE)).isEqualTo(LiveVoiceScope.EVERYONE);
        verify(notices).voiceBehind();
    }

    @Test
    void aQueueThatAlwaysHoldsAFreshSegmentStillCountsAsKeepingUp() {
        when(readiness.everyoneAllowed()).thenReturn(true);
        queue.offer(LiveVoiceFixtures.segment(ServerKeyScope.FULL, clock.instant()));
        clock.advance(LiveVoiceCoverage.BACKLOG_LIMIT.plusSeconds(1));
        assertThat(coverage.refresh(EVERYONE)).isEqualTo(LiveVoiceScope.WATCHED);

        Duration sample = Duration.ofMinutes(1);
        for (Duration kept = sample; kept.compareTo(LiveVoiceCoverage.RECOVERY) < 0; kept = kept.plus(sample)) {
            clock.advance(sample);
            holdOnlyAFreshSegment();
            assertThat(coverage.refresh(EVERYONE)).isEqualTo(LiveVoiceScope.WATCHED);
        }
        clock.advance(sample);
        holdOnlyAFreshSegment();
        assertThat(coverage.refresh(EVERYONE)).isEqualTo(LiveVoiceScope.EVERYONE);
    }

    private void holdOnlyAFreshSegment() {
        queue.clear();
        queue.offer(LiveVoiceFixtures.segment(ServerKeyScope.FULL, clock.instant()));
    }
}
