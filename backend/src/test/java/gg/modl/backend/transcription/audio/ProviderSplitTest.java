package gg.modl.backend.transcription.audio;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import gg.modl.voice.format.SpeechOnlyTrackWriter;
import gg.modl.voice.format.TimeSpan;
import java.util.List;
import org.junit.jupiter.api.Test;

class ProviderSplitTest {
    @Test
    void spansThatFitTogetherStayInOneRequest() {
        List<TimeSpan> spans = List.of(new TimeSpan(0, 1_000), new TimeSpan(5_000, 6_000));

        assertThat(ProviderSplit.split(spans, 10_000)).containsExactly(spans);
        assertThat(ProviderSplit.requestMs(spans)).isEqualTo(2_000 + SpeechOnlyTrackWriter.JOIN_MS);
    }

    @Test
    void everyRequestStaysWithinTheProviderLimitCountingTheJoins() {
        List<TimeSpan> spans = List.of(new TimeSpan(0, 4_000), new TimeSpan(10_000, 14_000), new TimeSpan(20_000, 21_000));

        List<List<TimeSpan>> groups = ProviderSplit.split(spans, 8_000);

        assertThat(groups).containsExactly(List.of(new TimeSpan(0, 4_000)),
            List.of(new TimeSpan(10_000, 14_000), new TimeSpan(20_000, 21_000)));
        assertThat(groups).allSatisfy(group -> assertThat(ProviderSplit.requestMs(group)).isLessThanOrEqualTo(8_000));
    }

    @Test
    void aSpanLongerThanTheLimitIsCutIntoPieces() {
        List<List<TimeSpan>> groups = ProviderSplit.split(List.of(new TimeSpan(0, 25_000)), 10_000);

        assertThat(groups).containsExactly(List.of(new TimeSpan(0, 10_000)), List.of(new TimeSpan(10_000, 20_000)),
            List.of(new TimeSpan(20_000, 25_000)));
    }

    @Test
    void overlappingSpansAreMergedFirst() {
        assertThat(ProviderSplit.split(List.of(new TimeSpan(0, 2_000), new TimeSpan(1_000, 3_000)), 10_000))
            .containsExactly(List.of(new TimeSpan(0, 3_000)));
        assertThat(ProviderSplit.requestMs(List.of())).isZero();
        assertThrows(IllegalArgumentException.class, () -> ProviderSplit.split(List.of(), 0));
    }
}
