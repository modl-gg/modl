package gg.modl.backend.ai.analysis;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class EvidenceTextTest {
    @Test
    void theWholeLineMatchesIgnoringCaseColourAndSpacing() {
        assertThat(EvidenceText.quotes("&cYou are  TRASH", "you are trash")).isTrue();
        assertThat(EvidenceText.quotes("ok", "ok")).isTrue();
    }

    @Test
    void aPartialQuoteNeedsThreeCodePointsOnWordBoundaries() {
        assertThat(EvidenceText.quotes("you are trash, really", "are trash,")).isTrue();
        assertThat(EvidenceText.quotes("lollipop", "lol")).isFalse();
        assertThat(EvidenceText.quotes("lol you lost", "lol")).isTrue();
        assertThat(EvidenceText.quotes("you are trash", "re tr")).isFalse();
        assertThat(EvidenceText.quotes("you are trash", "re")).isFalse();
    }

    @Test
    void scriptsWithoutWordSpacingMatchAnySubstring() {
        assertThat(EvidenceText.quotes("お前は本当にゴミだ", "本当にゴミ")).isTrue();
        assertThat(EvidenceText.quotes("你是个垃圾玩家", "垃圾")).isFalse();
        assertThat(EvidenceText.quotes("你是个垃圾玩家", "个垃圾")).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"\u200b", "\u200d", "\u00ad"})
    void anInvisibleCharacterInsideAWordHidesNothing(String invisible) {
        String hidden = "you are tr" + invisible + "ash";

        assertThat(EvidenceText.quotes(hidden, "trash")).isTrue();
        assertThat(EvidenceText.quotes("you are trash", "tr" + invisible + "ash")).isTrue();
        assertThat(EvidenceText.quotes(hidden, "tr" + invisible + "ash")).isTrue();
        assertThat(EvidenceText.displayable("§" + invisible + "chello")).isEqualTo("hello");
    }

    @ParameterizedTest
    @ValueSource(strings = {"\n", "\u00a0", "\u2028"})
    void separatorsStillSeparateWords(String separator) {
        assertThat(EvidenceText.displayable("you" + separator + "are")).isEqualTo("you are");
        assertThat(EvidenceText.quotes("trash" + separator + "talk", "trash")).isTrue();
    }

    @Test
    void aLaterOccurrenceOnABoundaryStillMatches() {
        assertThat(EvidenceText.quotes("trashy trash", "trash")).isTrue();
    }
}
