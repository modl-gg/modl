package gg.modl.backend.content;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class CappedTextTest {
    private static final String FACE = "\uD83D\uDE00";

    @Test
    void textUpToTheLimitStaysTheSame() {
        assertThat(CappedText.of("", 3)).isEmpty();
        assertThat(CappedText.of("abc", 3)).isEqualTo("abc");
        assertThat(CappedText.of(FACE + FACE + FACE, 3)).isEqualTo(FACE + FACE + FACE);
    }

    @Test
    void longerTextIsCutAtTheLimitInCodePoints() {
        assertThat(CappedText.of("abcd", 3)).isEqualTo("abc");
        assertThat(CappedText.of("ab" + FACE + "d", 3)).isEqualTo("ab" + FACE);
        assertThat(CappedText.of("abcd", 0)).isEmpty();
    }
}
