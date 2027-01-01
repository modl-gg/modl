package gg.modl.backend.database.text;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class VisibleTextTest {
    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "\n\t", "\u00A0", "\u200B", "\u2060\uFEFF", "\u3000", "\u2800", "\u3164", "\u115F\u1160", "\uFFA0",
        "\u00AD", "\u202E", "\uFE0F", "\u0007", "\uDB40\uDC41", " \u00A0\u200B "})
    void textThatShowsNothingIsEmpty(String text) {
        assertThat(VisibleText.isIn(text)).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"a", "\u200Ba\u200B", "!", "нет", "はい", "ไม่", "\uD83D\uDC4D", "\u2764\uFE0F", "0"})
    void textThatShowsSomethingIsNot(String text) {
        assertThat(VisibleText.isIn(text)).isTrue();
    }

    @Test
    void oneVisibleCharacterAmongInvisibleOnesIsEnough() {
        assertThat(VisibleText.isIn("\u00A0\u200B.\u2060")).isTrue();
    }
}
