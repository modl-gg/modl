package gg.modl.backend.transcription.transcript;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class TranscriptLineTest {
    @Test
    void theKeyFollowsTheLineAndNotItsPositionInARun() {
        TranscriptLine windowed = new TranscriptLine(1, 4_000, 4_600, "you are terrible", 0.05, false, false);
        TranscriptLine fullTrack = new TranscriptLine(3, 4_000, 4_700, " You  are terrible ", 0.1, false, false);

        assertThat(fullTrack.key()).isEqualTo(windowed.key()).hasSize(24);
    }

    @Test
    void anotherLineAtTheSameIndexHasAnotherKey() {
        TranscriptLine quoted = new TranscriptLine(1, 4_000, 4_600, "you are terrible", 0.05, false, false);

        assertThat(new TranscriptLine(1, 900, 1_400, "good game", 0.05, false, false).key()).isNotEqualTo(quoted.key());
        assertThat(new TranscriptLine(1, 6_000, 6_600, "you are terrible", 0.05, false, false).key()).isNotEqualTo(quoted.key());
    }
}
