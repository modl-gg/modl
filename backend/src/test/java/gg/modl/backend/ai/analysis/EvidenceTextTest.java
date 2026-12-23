package gg.modl.backend.ai.analysis;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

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

    @Test
    void aLaterOccurrenceOnABoundaryStillMatches() {
        assertThat(EvidenceText.quotes("trashy trash", "trash")).isTrue();
    }
}
