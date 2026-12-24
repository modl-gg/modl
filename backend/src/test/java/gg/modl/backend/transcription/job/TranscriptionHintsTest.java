package gg.modl.backend.transcription.job;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Set;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class TranscriptionHintsTest {
    private static final Set<String> DENY_TERMS = Set.of("slur", "badword");

    @Test
    void speakerNamesComeFirstThenTheServerThenTheTerms() {
        List<String> hints = TranscriptionHints.of(List.of("Steve", "Alex"), "Survival", List.of("creeper", "nether"), term -> false);

        assertThat(hints).containsExactly("Steve", "Alex", "Survival", "creeper", "nether");
    }

    @Test
    void denyTermsAreNeverHinted() {
        List<String> hints = TranscriptionHints.of(List.of("Steve"), "Survival", List.of("creeper", "slur", "badword"),
            DENY_TERMS::contains);

        assertThat(hints).containsExactly("Steve", "Survival", "creeper").doesNotContainAnyElementsOf(DENY_TERMS);
    }

    @Test
    void duplicatesBlanksAndLongTermsAreLeftOut() {
        String tooLong = "x".repeat(TranscriptionHints.MAX_HINT_CHARS + 1);
        List<String> hints = TranscriptionHints.of(List.of("Steve", " steve ", ""), "Survival", List.of(tooLong, "  ", "STEVE"),
            term -> false);

        assertThat(hints).containsExactly("Steve", "Survival");
    }

    @Test
    void theListIsCapped() {
        List<String> terms = IntStream.range(0, TranscriptionHints.MAX_HINTS * 2).mapToObj(index -> "term" + index).toList();

        assertThat(TranscriptionHints.of(List.of(), "Survival", terms, term -> false)).hasSize(TranscriptionHints.MAX_HINTS);
    }
}
