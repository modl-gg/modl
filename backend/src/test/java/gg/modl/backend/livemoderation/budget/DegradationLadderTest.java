package gg.modl.backend.livemoderation.budget;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import gg.modl.backend.livemoderation.LiveModerationNotices;
import gg.modl.backend.livemoderation.settings.LiveUsageLimits;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class DegradationLadderTest {
    private static final Instant RESET = Instant.parse("2026-12-02T00:00:00Z");

    private final LiveUsage usage = mock(LiveUsage.class);
    private final LiveModerationNotices notices = mock(LiveModerationNotices.class);
    private final DegradationLadder ladder = new DegradationLadder(usage, notices);

    @Test
    void theStateFollowsTheBudgetWithoutAnyFinding() {
        used(1.0);
        assertThat(ladder.stateFor(LiveUsageLimits.DEFAULTS)).isEqualTo(LadderState.PAUSED);

        used(0);
        assertThat(ladder.stateFor(LiveUsageLimits.DEFAULTS)).isEqualTo(LadderState.NORMAL);
        verifyNoInteractions(notices);
    }

    @Test
    void askingForTheStateDoesNotSwallowTheNotice() {
        used(1.0);
        ladder.stateFor(LiveUsageLimits.DEFAULTS);

        ladder.current(LiveUsageLimits.DEFAULTS);

        verify(notices).paused(RESET);
    }

    @Test
    void everyChangeIsAnnouncedOnce() {
        used(0.7);
        assertThat(ladder.current(LiveUsageLimits.DEFAULTS)).isEqualTo(LadderState.SEVERE_ONLY);
        used(0.9);
        assertThat(ladder.current(LiveUsageLimits.DEFAULTS)).isEqualTo(LadderState.REPORTS_ONLY);
        ladder.current(LiveUsageLimits.DEFAULTS);
        used(1.0);
        assertThat(ladder.current(LiveUsageLimits.DEFAULTS)).isEqualTo(LadderState.PAUSED);
        ladder.current(LiveUsageLimits.DEFAULTS);
        used(0);
        assertThat(ladder.current(LiveUsageLimits.DEFAULTS)).isEqualTo(LadderState.NORMAL);

        verify(notices, times(1)).limited(DegradationLadder.POOL, RESET);
        verify(notices, times(1)).paused(RESET);
        verifyNoMoreInteractions(notices);
    }

    private void used(double share) {
        when(usage.share(any())).thenReturn(new LiveUsage.BudgetShare(share, RESET));
    }
}
