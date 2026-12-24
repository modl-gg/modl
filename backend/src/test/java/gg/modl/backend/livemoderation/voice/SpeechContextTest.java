package gg.modl.backend.livemoderation.voice;

import static gg.modl.backend.livemoderation.voice.LiveVoiceFixtures.SPEAKER;
import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.livemoderation.voice.VoiceLogs.HeardSegment;
import java.util.List;
import org.junit.jupiter.api.Test;

class SpeechContextTest {
    private final SpeechContext context = new SpeechContext();

    @Test
    void aFlaggedSegmentIsLoggedWithOneSegmentOnEachSide() {
        HeardSegment first = heard(0);
        HeardSegment before = heard(20);
        HeardSegment flagged = heard(40);
        HeardSegment after = heard(60);

        assertThat(context.toLog(SPEAKER, first, false)).isEmpty();
        assertThat(context.toLog(SPEAKER, before, false)).isEmpty();
        assertThat(context.toLog(SPEAKER, flagged, true)).containsExactly(before, flagged);
        assertThat(context.toLog(SPEAKER, after, false)).containsExactly(after);
        assertThat(context.toLog(SPEAKER, heard(80), false)).isEmpty();
    }

    @Test
    void aSegmentIsLoggedOnlyOnce() {
        HeardSegment flagged = heard(0);
        HeardSegment between = heard(20);
        HeardSegment again = heard(40);

        assertThat(context.toLog(SPEAKER, flagged, true)).containsExactly(flagged);
        assertThat(context.toLog(SPEAKER, between, false)).containsExactly(between);
        assertThat(context.toLog(SPEAKER, again, true)).containsExactly(again);
    }

    @Test
    void speechFromLongAgoIsNoContext() {
        context.toLog(SPEAKER, heard(0), false);

        HeardSegment flagged = heard(600);
        assertThat(context.toLog(SPEAKER, flagged, true)).containsExactly(flagged);
        assertThat(context.toLog(SPEAKER, heard(1_200), false)).isEmpty();
    }

    private static HeardSegment heard(long afterSeconds) {
        return new HeardSegment("lobby", LiveVoiceFixtures.NOW.plusSeconds(afterSeconds), List.of(), null);
    }
}
