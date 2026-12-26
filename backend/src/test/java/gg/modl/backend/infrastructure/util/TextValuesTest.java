package gg.modl.backend.infrastructure.util;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

class TextValuesTest {
    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", " ", "\t\n"})
    void aTextWithoutContentIsNoText(String value) {
        assertThat(TextValues.blankToNull(value)).isNull();
        assertThat(TextValues.trimmedOrNull(value)).isNull();
    }

    @Test
    void onlyTheTrimmingFormChangesAText() {
        assertThat(TextValues.blankToNull(" text ")).isEqualTo(" text ");
        assertThat(TextValues.trimmedOrNull(" text ")).isEqualTo("text");
    }
}
